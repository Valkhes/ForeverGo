package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import android.util.SparseArray;

import com.winlator.renderer.ASurfaceRenderer;
import com.winlator.renderer.GPUImage;
import com.winlator.renderer.Texture;
import com.winlator.renderer.VulkanRenderer;
import com.winlator.renderer.XServerRenderer;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xenvironment.components.VortekRendererComponent;
import com.winlator.xserver.Bitmask;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.Pixmap;
import com.winlator.xserver.Window;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadMatch;
import com.winlator.xserver.errors.BadPixmap;
import com.winlator.xserver.errors.BadWindow;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.PresentCompleteNotify;
import com.winlator.xserver.events.PresentIdleNotify;

import java.io.IOException;

public class PresentExtension implements Extension {
    public static final byte MAJOR_OPCODE = -103;
    public enum Kind { PIXMAP, MSC_NOTIFY }
    public enum Mode { COPY, FLIP, SKIP }

    private final SparseArray<Event> events = new SparseArray<>();
    private SyncExtension syncExtension;
    private byte firstEventId = 0;
    private byte firstErrorId = 0;

    // Target FPS for the back-pressure limiter. 0 disables limiting (notifies fire
    // immediately). Set from XServerScreen when the user toggles the FPS cap.
    private volatile int frameRateLimit = 0;

    // Mailbox semantics for the pacing scheduler: when a new present supersedes a
    // still-pending pixmap on the same window, release the superseded one
    // immediately instead of holding it to the schedule. Armed only while
    // bionic-fg is active — the layer owns base pacing then, and it presents at
    // multiplier x the cap, so releases must track presents or its generated
    // frames starve the swapchain.
    private volatile boolean eagerIdleRelease = false;

    public void setEagerIdleRelease(boolean eager) {
        this.eagerIdleRelease = eager;
    }

    private static class PendingIdle {
        Window window; Pixmap pixmap; int serial; int idleFence;
        long targetNs;
        int  vsyncSkips;    // vsyncs left to skip before firing (for fps < refresh)
        PendingIdle(Window w, Pixmap p, int s, int f, long t, int sk) {
            window = w; pixmap = p; serial = s; idleFence = f; targetNs = t; vsyncSkips = sk;
        }
    }

    private final java.util.concurrent.PriorityBlockingQueue<PendingIdle> vsyncQueue =
            new java.util.concurrent.PriorityBlockingQueue<>(11,
                    java.util.Comparator.comparingLong(p -> p.targetNs));

    private volatile android.view.Choreographer choreographer = null;
    private volatile android.os.HandlerThread vsyncThread = null;
    private volatile android.os.Handler vsyncHandler = null;
    private volatile long lastVsyncNs = 0L;
    private volatile boolean choreographerChecked = false;
    private volatile boolean closed = false;
    private final Object choreographerLock = new Object();

    private volatile Thread cpuPacerThread = null;
    // A raised cap releases the queued frames at once: they hold release times of the old, slower rate.
    private volatile boolean flushQueued = false;
    private final java.util.concurrent.PriorityBlockingQueue<PendingIdle> cpuQueue =
            new java.util.concurrent.PriorityBlockingQueue<>(11,
                    java.util.Comparator.comparingLong(p -> p.targetNs));

    private static final long FIRE_EARLY_NS = 700_000L; // 0.7 ms

    public void setFrameRateLimit(int limit) {
        int next = Math.max(0, limit);
        int old = this.frameRateLimit;
        this.frameRateLimit = next;
        if (old == 0 || (next != 0 && next <= old)) return;

        windowTimings.clear();
        flushQueued = true;
        java.util.concurrent.locks.LockSupport.unpark(cpuPacerThread);
        android.os.Handler vh = vsyncHandler;
        if (vh != null) {
            vh.post(this::flushPendingIdles);
        } else {
            flushPendingIdles();
        }
    }

    private void flushPendingIdles() {
        PendingIdle p;
        while ((p = vsyncQueue.poll()) != null) {
            sendIdleNotify(p.window, p.pixmap, p.serial, p.idleFence);
        }
    }

    public void close() {
        synchronized (choreographerLock) {
            // A present that comes in during the shutdown must not start a new pacer, which nothing would stop.
            closed = true;
            if (vsyncThread != null) {
                vsyncThread.quitSafely();
                vsyncThread = null;
                vsyncHandler = null;
            }
            choreographer = null;
            if (cpuPacerThread != null) {
                cpuPacerThread.interrupt();
                cpuPacerThread = null;
            }
        }
    }

    private android.view.Choreographer tryGetChoreographer(VulkanRenderer renderer) {
        if (choreographerChecked) return choreographer;
        synchronized (choreographerLock) {
            if (closed || choreographerChecked) return choreographer;
            choreographerChecked = true;
            android.os.HandlerThread ht = null;
            try {
                // Obtain Choreographer on a dedicated Looper thread: the X11 epoll thread has no Looper,
                // and running sendIdleNotify on Android's main UI thread would risk stalling UI/input.
                ht = new android.os.HandlerThread("PresentPacer-VSync", android.os.Process.THREAD_PRIORITY_DISPLAY);
                ht.setDaemon(true);
                ht.start();
                android.os.Looper looper = ht.getLooper();
                if (looper != null) {
                    android.os.Handler handler = new android.os.Handler(looper);
                    final android.view.Choreographer[] holder = new android.view.Choreographer[1];
                    final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
                    handler.post(() -> {
                        try {
                            holder[0] = android.view.Choreographer.getInstance();
                        } catch (Throwable ignored) {
                        } finally {
                            latch.countDown();
                        }
                    });
                    if (latch.await(500, java.util.concurrent.TimeUnit.MILLISECONDS) && holder[0] != null) {
                        vsyncThread = ht;
                        vsyncHandler = handler;
                        choreographer = holder[0];
                    }
                }
            } catch (Throwable ignored) {
                android.util.Log.w("PresentExtension", "Choreographer unavailable, using CPU pacer");
            }
            if (choreographer == null) {
                if (ht != null) ht.quitSafely();
                startCpuPacer();
            }
            return choreographer;
        }
    }

    private void startCpuPacer() {
        if (cpuPacerThread != null) return;
        cpuPacerThread = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                if (flushQueued) {
                    flushQueued = false;
                    windowTimings.clear();
                    PendingIdle q;
                    while ((q = cpuQueue.poll()) != null) sendIdleNotify(q.window, q.pixmap, q.serial, q.idleFence);
                }

                // Parked, never spinning: this thread runs whenever a cap is on, which is when power matters.
                PendingIdle p = cpuQueue.peek();
                if (p == null) {
                    java.util.concurrent.locks.LockSupport.park();
                    continue;
                }

                long wait = p.targetNs - System.nanoTime();
                if (wait > 0) java.util.concurrent.locks.LockSupport.parkNanos(wait);
                else if (cpuQueue.remove(p)) sendIdleNotify(p.window, p.pixmap, p.serial, p.idleFence);
            }
        }, "PresentPacer-CPU");
        cpuPacerThread.setDaemon(true);
        cpuPacerThread.setPriority(Thread.MAX_PRIORITY);
        cpuPacerThread.start();
    }

    private final java.util.concurrent.atomic.AtomicBoolean choreographerPosted =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private final android.view.Choreographer.FrameCallback vsyncCallback = frameTimeNs -> {
        choreographerPosted.set(false);
        lastVsyncNs = frameTimeNs;
        releaseDue(frameTimeNs);
        if (!vsyncQueue.isEmpty()) postChoreographerCallback();
    };

    // Android may send no vsync while the screen is off or the app is in the background. The game would wait for its
    // buffers forever, and couldn't save and close, so frames this late are released without one.
    private static final long NO_VSYNC_NS = 50_000_000L;
    private static final long NO_VSYNC_CHECK_MS = 100L;
    private final java.util.concurrent.atomic.AtomicBoolean vsyncCheckPosted =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private final Runnable vsyncCheck = () -> {
        vsyncCheckPosted.set(false);
        releaseDue(System.nanoTime() - NO_VSYNC_NS);
        postVsyncCheck();
    };

    private void postVsyncCheck() {
        android.os.Handler vh = vsyncHandler;
        if (vh == null || vsyncQueue.isEmpty() || !vsyncCheckPosted.compareAndSet(false, true)) return;
        vh.postDelayed(vsyncCheck, NO_VSYNC_CHECK_MS);
    }

    private void releaseDue(long nowNs) {
        while (true) {
            PendingIdle p = vsyncQueue.peek();
            if (p == null || nowNs < p.targetNs) break;
            if (p.vsyncSkips > 0) {
                p.vsyncSkips--;
                break;
            }
            if (vsyncQueue.remove(p)) {
                sendIdleNotify(p.window, p.pixmap, p.serial, p.idleFence);
            }
        }
    }

    private void postChoreographerCallback() {
        android.view.Choreographer ch = choreographer;
        if (ch == null || !choreographerPosted.compareAndSet(false, true)) return;
        ch.postFrameCallback(vsyncCallback);
    }

    private static class WindowTiming { long nextIdleNs = 0; }
    private final java.util.concurrent.ConcurrentHashMap<Integer, WindowTiming> windowTimings =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Computes the next target idle release timestamp. When re-anchoring after a gap (or first frame),
     * aligns to the most recent hardware VSync edge when available so a frame submitted slightly after
     * VSync 0 doesn't miss VSync N and drop to half rate.
     */
    static long computeNextIdleNs(long prevNextIdleNs, long nowNs, long lastVsyncNs, long frameNs) {
        if (prevNextIdleNs <= nowNs - frameNs) {
            if (lastVsyncNs > 0L && nowNs >= lastVsyncNs && (nowNs - lastVsyncNs) < frameNs) {
                return lastVsyncNs + frameNs;
            }
            return nowNs + frameNs;
        }
        return prevNextIdleNs + frameNs;
    }

    private void scheduleIdleNotify(Window window, Pixmap pixmap, int serial,
                                    int idleFence, int targetFps, VulkanRenderer renderer) {
        if (closed) return;
        if (targetFps <= 0) {
            sendIdleNotify(window, pixmap, serial, idleFence);
            return;
        }

        final long frameNs = 1_000_000_000L / targetFps;
        long now = System.nanoTime();

        WindowTiming wt = windowTimings.computeIfAbsent(window.id, k -> new WindowTiming());
        wt.nextIdleNs = computeNextIdleNs(wt.nextIdleNs, now, lastVsyncNs, frameNs);
        long fireTime = wt.nextIdleNs - FIRE_EARLY_NS;

        android.view.Choreographer ch = tryGetChoreographer(renderer);
        if (ch != null) {
            if (eagerIdleRelease) {
                for (PendingIdle q : vsyncQueue) {
                    if (q.window == window && vsyncQueue.remove(q)) {
                        sendIdleNotify(q.window, q.pixmap, q.serial, q.idleFence);
                    }
                }
            }
            vsyncQueue.offer(new PendingIdle(window, pixmap, serial, idleFence, fireTime, 0));
            postChoreographerCallback();
            postVsyncCheck();
        } else {
            if (eagerIdleRelease) {
                for (PendingIdle q : cpuQueue) {
                    if (q.window == window && cpuQueue.remove(q)) {
                        sendIdleNotify(q.window, q.pixmap, q.serial, q.idleFence);
                    }
                }
            }
            cpuQueue.offer(new PendingIdle(window, pixmap, serial, idleFence, fireTime, 0));
            java.util.concurrent.locks.LockSupport.unpark(cpuPacerThread);
        }
    }

    private static abstract class ClientOpcodes {
        static final byte QUERY_VERSION = 0;
        static final byte PRESENT_PIXMAP = 1;
        static final byte SELECT_INPUT = 3;
    }

    private static class Event {
        Window window;
        XClient client;
        int id;
        Bitmask mask;
    }

    @Override
    public String getName() { return "Present"; }

    @Override
    public byte getMajorOpcode() { return MAJOR_OPCODE; }

    @Override
    public int getNumEvents() { return 2; }

    @Override
    public int getNumErrors() { return 0; }

    @Override
    public void setFirstEventId(byte id) { this.firstEventId = id; }

    @Override
    public void setFirstErrorId(byte id) { this.firstErrorId = id; }

    @Override
    public byte getFirstEventId() { return firstEventId; }

    @Override
    public byte getFirstErrorId() { return firstErrorId; }

    private void sendIdleNotify(Window window, Pixmap pixmap, int serial, int idleFence) {
        if (idleFence != 0 && syncExtension != null) syncExtension.setTriggered(idleFence);
        synchronized (events) {
            for (int i = 0; i < events.size(); i++) {
                Event e = events.valueAt(i);
                if (e.window == window && e.mask.isSet(PresentIdleNotify.getEventMask())) {
                    e.client.sendEvent(new PresentIdleNotify(e.id, window, pixmap, serial, idleFence));
                }
            }
        }
    }

    private void sendCompleteNotify(Window window, int serial, Kind kind, Mode mode, long ust, long msc) {
        synchronized (events) {
            for (int i = 0; i < events.size(); i++) {
                Event e = events.valueAt(i);
                if (e.window == window && e.mask.isSet(PresentCompleteNotify.getEventMask())) {
                    e.client.sendEvent(new PresentCompleteNotify(e.id, window, serial, kind, mode, ust, msc));
                }
            }
        }
    }

    private static void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        inputStream.skip(8);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt(1);
            outputStream.writeInt(0);
            outputStream.writePad(16);
        }
    }

    private void presentPixmap(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int windowId = inputStream.readInt();
        int pixmapId = inputStream.readInt();
        int serial = inputStream.readInt();
        inputStream.skip(8);
        short xOff = inputStream.readShort();
        short yOff = inputStream.readShort();
        inputStream.skip(8);
        int idleFence = inputStream.readInt();
        inputStream.skip(client.getRemainingRequestLength());

        final Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        final Pixmap pixmap = client.xServer.pixmapManager.getPixmap(pixmapId);
        if (pixmap == null) throw new BadPixmap(pixmapId);

        Drawable content = window.getContent();
        int contentDepth = content.visual.depth;
        int pixmapDepth = pixmap.drawable.visual.depth;
        boolean depthCompat = (contentDepth == pixmapDepth) ||
                ((contentDepth == 24 || contentDepth == 32) && (pixmapDepth == 24 || pixmapDepth == 32));
        if (!depthCompat) throw new BadMatch();

        final XServerRenderer xr = client.xServer.getRenderer();
        final VulkanRenderer vr = (xr instanceof VulkanRenderer) ? (VulkanRenderer) xr : null;
        final ASurfaceRenderer asr = (xr instanceof ASurfaceRenderer) ? (ASurfaceRenderer) xr : null;
        final int targetFps = this.frameRateLimit;

        long ust = System.nanoTime() / 1000;
        long msc = ust / (targetFps > 0 ? (1_000_000L / targetFps) : (1_000_000L / 60));

        if (!client.xServer.isFlatPresentationEnabled()) {
            sendCompleteNotify(window, serial, Kind.PIXMAP, Mode.SKIP, ust, msc);
            if (targetFps > 0) scheduleIdleNotify(window, pixmap, serial, idleFence, targetFps, vr);
            else sendIdleNotify(window, pixmap, serial, idleFence);
            return;
        }

        synchronized (content.renderLock) {
            if (asr != null) {
                content.setTexture(pixmap.drawable.getTexture());
                sendCompleteNotify(window, serial, Kind.PIXMAP, Mode.FLIP, ust, msc);
                if (window.attributes.isMapped()) {
                    asr.onUpdateWindowContent(window);
                }
                if (targetFps > 0) scheduleIdleNotify(window, pixmap, serial, idleFence, targetFps, vr);
                else sendIdleNotify(window, pixmap, serial, idleFence);
            } else if (vr != null && window.attributes.isMapped()) {
                sendCompleteNotify(window, serial, Kind.PIXMAP, Mode.COPY, ust, msc);
                vr.onUpdateWindowContentDirect(window, pixmap.drawable, xOff, yOff);
                if (targetFps > 0) scheduleIdleNotify(window, pixmap, serial, idleFence, targetFps, vr);
                else sendIdleNotify(window, pixmap, serial, idleFence);
            } else {
                // GL Renderer
                content.copyArea((short)0, (short)0, xOff, yOff,
                        pixmap.drawable.width, pixmap.drawable.height, pixmap.drawable);
                sendCompleteNotify(window, serial, Kind.PIXMAP, Mode.COPY, ust, msc);
                if (targetFps > 0) scheduleIdleNotify(window, pixmap, serial, idleFence, targetFps, vr);
                else sendIdleNotify(window, pixmap, serial, idleFence);
            }
        }
    }

    private void selectInput(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int eventId = inputStream.readInt();
        int windowId = inputStream.readInt();
        Bitmask mask = new Bitmask(inputStream.readInt());

        Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        if (GPUImage.isSupported() && !mask.isEmpty()) {
            Drawable content = window.getContent();
            final Texture oldTexture = content.getTexture();
            if (oldTexture != null && !(oldTexture instanceof GPUImage)) {
                XServerRenderer r = client.xServer.getRenderer();
                if (r != null)
                    r.getRendererView().queueEvent(() -> VortekRendererComponent.destroyTexture(oldTexture));
            }
            if (!(content.getTexture() instanceof GPUImage))
                content.setTexture(new GPUImage(content.width, content.height));
        }

        synchronized (events) {
            Event event = events.get(eventId);
            if (event != null) {
                if (event.window != window || event.client != client) throw new BadMatch();
                if (!mask.isEmpty()) event.mask = mask;
                else events.remove(eventId);
            } else {
                event = new Event();
                event.id = eventId;
                event.window = window;
                event.client = client;
                event.mask = mask;
                events.put(eventId, event);
            }
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();
        if (syncExtension == null) syncExtension = client.xServer.getExtension(SyncExtension.MAJOR_OPCODE);

        switch (opcode) {
            case ClientOpcodes.QUERY_VERSION:
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.PRESENT_PIXMAP:
                try (XLock lock = client.xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
                    presentPixmap(client, inputStream, outputStream);
                }
                break;
            case ClientOpcodes.SELECT_INPUT:
                try (XLock lock = client.xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
                    selectInput(client, inputStream, outputStream);
                }
                break;
            default:
                throw new BadImplementation();
        }
    }
}
