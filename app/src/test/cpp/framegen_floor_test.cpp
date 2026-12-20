// Host test for the engines' lowest frame rate (framegen_floor.h). Run: tools/test_framegen.sh
#undef NDEBUG
#include "framegen_floor.h"
#include <cassert>
#include <cstdio>
#include <random>

struct Game {
    FramegenFloor floor{20};
    std::mt19937 random{7};
    double t = 1e9;
    int frames = 0, on = 0, changes = 0;
    bool last = false;

    // Frames at `fps` for `seconds`, each up to `jitterMs` early or late. A cap keeps the average.
    void play(double fps, double seconds, double jitterMs = 4) {
        std::uniform_real_distribution<double> jitter(-jitterMs, jitterMs);
        for (int i = 0, n = (int)(fps * seconds); i < n; i++) {
            t += 1e9 / fps;
            step(t + jitter(random) * 1e6);
        }
    }
    void step(double at) {
        const bool now = floor.allows((uint64_t)at);
        frames++;
        on += now;
        changes += now != last;
        last = now;
    }
    void count() { frames = on = changes = 0; }
};

int main() {
    // A steady cap at or above the floor is never paused.
    for (double cap : {20.0, 19.8, 22.0, 25.0, 30.0}) {
        Game g;
        g.play(cap, 2);
        assert(g.last);
        g.count();
        g.play(cap, 120);
        assert(g.on == g.frames && !g.changes);
    }

    // Dips and comes back: the owner's flight at a 25 cap, and the same at 22 and 20.
    for (double cap : {25.0, 22.0, 20.0}) {
        Game g;
        g.play(cap, 20);
        g.play(17, 4);
        assert(!g.last);
        g.count();
        g.play(cap, 5);
        assert(g.last && g.changes == 1);
    }

    // One hitch pauses nothing.
    Game hitch;
    hitch.play(25, 10);
    hitch.t += 200e6;
    hitch.count();
    hitch.play(25, 10);
    assert(!hitch.changes);

    // Below the floor it stays off.
    Game slow;
    slow.play(18, 60);
    assert(!slow.on);

    // Hovering at the floor, the worst case for flapping.
    for (double fps : {19.0, 19.2, 19.4, 19.6}) {
        Game hover;
        hover.play(25, 5);
        hover.count();
        hover.play(fps, 120, 12);
        printf("hovering at %.1f for 2 min: %d changes, on for %d %%\n", fps, hover.changes, 100 * hover.on / hover.frames);
        assert(hover.changes <= 12);
    }

    // A flight at a 25 cap with a dip every few seconds, where coming back only at 24 left it off most of the time.
    Game flight;
    flight.play(25, 5);
    flight.count();
    for (int i = 0; i < 20; i++) {
        flight.play(23.5, 6);
        flight.play(18, 2);
    }
    printf("6 s at 23.5, 2 s at 18, for 160 s: %d changes, on for %d %%\n", flight.changes, 100 * flight.on / flight.frames);
    assert(flight.on > flight.frames / 2);

    // A break, such as a paused game, starts the average again and is no slow frame.
    Game pause;
    pause.play(25, 5);
    pause.t += 5e9;
    pause.play(25, 2);
    assert(pause.last);
    puts("framegen_floor_test: ok");
}
