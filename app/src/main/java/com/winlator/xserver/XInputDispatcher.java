package com.winlator.xserver;

import java.util.ArrayDeque;

/**
 * Offloads X11 pointer and keyboard injection from Android's UI thread onto a single dedicated
 * daemon thread while preserving strict FIFO ordering.
 *
 * Benefits:
 * - Android's UI thread never blocks on XServer locks or blocking Unix-socket writes (preventing
 *   touch jank during frame hitches and eliminating UI ANRs if Wine stops draining X11 events).
 * - Back-to-back pointer moves queued while the worker is busy coalesce in place, reducing
 *   XServer lock acquisitions and socket writes under high touch sampling rates (120-240 Hz).
 */
final class XInputDispatcher {
    static final int MAX_PENDING_EVENTS = 1024;

    interface Consumer {
        void onPointerMove(int x, int y);
        void onPointerMoveDelta(int dx, int dy);
        void onPointerButton(Pointer.Button button, boolean pressed);
        void onKeyPress(XKeycode keycode, int keysym, int shiftedKeysym, boolean hasShiftedKeysym, boolean autoRepeat);
        void onKeyRelease(XKeycode keycode);
        void onRawKeyPress(byte keycode, int keysym);
        void onRawKeyRelease(byte keycode);
    }

    private enum Kind {
        POINTER_MOVE,
        POINTER_MOVE_DELTA,
        POINTER_BUTTON,
        KEY_PRESS,
        KEY_RELEASE,
        RAW_KEY_PRESS,
        RAW_KEY_RELEASE,
    }

    private static final class Event {
        final Kind kind;
        int a;
        int b;
        int c;
        boolean flag1;
        boolean flag2;
        Pointer.Button button;
        XKeycode keycode;
        byte rawKeycode;

        Event(Kind kind) {
            this.kind = kind;
        }
    }

    private final Consumer consumer;
    private final ArrayDeque<Event> queue = new ArrayDeque<>(32);
    private Thread worker;
    private boolean closed;

    XInputDispatcher(Consumer consumer) {
        this.consumer = consumer;
    }

    synchronized void enqueuePointerMove(int x, int y) {
        if (closed) return;
        Event tail = queue.peekLast();
        if (tail != null && tail.kind == Kind.POINTER_MOVE) {
            tail.a = x;
            tail.b = y;
            return;
        }
        Event e = new Event(Kind.POINTER_MOVE);
        e.a = x;
        e.b = y;
        addAndNotifyLocked(e);
    }

    synchronized void enqueuePointerMoveDelta(int dx, int dy) {
        if (closed || (dx == 0 && dy == 0)) return;
        Event tail = queue.peekLast();
        if (tail != null && tail.kind == Kind.POINTER_MOVE_DELTA) {
            tail.a += dx;
            tail.b += dy;
            if (tail.a == 0 && tail.b == 0) {
                queue.removeLast();
            }
            return;
        }
        Event e = new Event(Kind.POINTER_MOVE_DELTA);
        e.a = dx;
        e.b = dy;
        addAndNotifyLocked(e);
    }

    synchronized void enqueuePointerButton(Pointer.Button button, boolean pressed) {
        if (closed || button == null) return;
        Event e = new Event(Kind.POINTER_BUTTON);
        e.button = button;
        e.flag1 = pressed;
        addAndNotifyLocked(e);
    }

    synchronized void enqueueKeyPress(XKeycode keycode, int keysym, int shiftedKeysym, boolean hasShiftedKeysym, boolean autoRepeat) {
        if (closed || keycode == null) return;
        Event e = new Event(Kind.KEY_PRESS);
        e.keycode = keycode;
        e.a = keysym;
        e.b = shiftedKeysym;
        e.flag1 = hasShiftedKeysym;
        e.flag2 = autoRepeat;
        addAndNotifyLocked(e);
    }

    synchronized void enqueueKeyRelease(XKeycode keycode) {
        if (closed || keycode == null) return;
        Event e = new Event(Kind.KEY_RELEASE);
        e.keycode = keycode;
        addAndNotifyLocked(e);
    }

    synchronized void enqueueRawKeyPress(byte keycode, int keysym) {
        if (closed) return;
        Event e = new Event(Kind.RAW_KEY_PRESS);
        e.rawKeycode = keycode;
        e.a = keysym;
        addAndNotifyLocked(e);
    }

    synchronized void enqueueRawKeyRelease(byte keycode) {
        if (closed) return;
        Event e = new Event(Kind.RAW_KEY_RELEASE);
        e.rawKeycode = keycode;
        addAndNotifyLocked(e);
    }

    private void addAndNotifyLocked(Event e) {
        if (queue.size() >= MAX_PENDING_EVENTS) {
            // If the X11 client is stalled, shed the oldest event so memory stays bounded.
            queue.pollFirst();
        }
        queue.addLast(e);
        ensureWorkerLocked();
        notifyAll();
    }

    private void ensureWorkerLocked() {
        if (worker != null) return;
        Thread t = new Thread(this::runLoop, "xserver-input");
        t.setDaemon(true);
        t.start();
        worker = t;
    }

    private void runLoop() {
        while (true) {
            Event next;
            synchronized (this) {
                while (!closed && queue.isEmpty()) {
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        if (closed) return;
                    }
                }
                if (closed) return;
                next = queue.pollFirst();
            }
            if (next != null) {
                dispatch(next);
            }
        }
    }

    private void dispatch(Event e) {
        try {
            switch (e.kind) {
                case POINTER_MOVE:
                    consumer.onPointerMove(e.a, e.b);
                    break;
                case POINTER_MOVE_DELTA:
                    consumer.onPointerMoveDelta(e.a, e.b);
                    break;
                case POINTER_BUTTON:
                    consumer.onPointerButton(e.button, e.flag1);
                    break;
                case KEY_PRESS:
                    consumer.onKeyPress(e.keycode, e.a, e.b, e.flag1, e.flag2);
                    break;
                case KEY_RELEASE:
                    consumer.onKeyRelease(e.keycode);
                    break;
                case RAW_KEY_PRESS:
                    consumer.onRawKeyPress(e.rawKeycode, e.a);
                    break;
                case RAW_KEY_RELEASE:
                    consumer.onRawKeyRelease(e.rawKeycode);
                    break;
            }
        } catch (Throwable ignored) {
            // Never let a single event exception kill the input worker.
        }
    }

    synchronized void close() {
        closed = true;
        queue.clear();
        notifyAll();
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }
}
