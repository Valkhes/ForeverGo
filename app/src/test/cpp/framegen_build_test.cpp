// Host test of the engine build that can be abandoned (framegen_build.h). Run: tools/test_framegen.sh
#undef NDEBUG
#include "framegen_build.h"
#include <atomic>
#include <cassert>
#include <cstdio>
#include <memory>
#include <thread>

static std::atomic<int> alive{0};

struct Engine {
    Engine() { alive++; }
    ~Engine() { alive--; }
};
using Build = FramegenBuild<std::unique_ptr<Engine>>;

static void await(const Build& build) { while (build.busy()) std::this_thread::yield(); }

int main() {
    {
        Build build;
        assert(!build.busy() && !build.take());
        build.start([] { return std::make_unique<Engine>(); });
        await(build);
        auto engine = build.take();
        assert(engine && *engine && !build.take() && alive == 1);
    }
    assert(alive == 0);

    // Switched off in the middle of a build: abandon() returns while it still runs, and nobody has to ask again.
    {
        Build build;
        std::promise<void> go;
        build.start([gate = go.get_future()]() mutable { gate.wait(); return std::make_unique<Engine>(); });
        build.abandon();
        assert(build.busy());
        go.set_value();
        await(build);
        assert(alive == 0 && !build.take());

        // On again: the next build counts.
        build.start([] { return std::make_unique<Engine>(); });
        await(build);
        assert(alive == 1 && build.take());
        assert(alive == 0);
    }

    // Switched off after the build and before the frame that would have taken the engine.
    {
        Build build;
        build.start([] { return std::make_unique<Engine>(); });
        await(build);
        build.abandon();
        assert(alive == 0 && !build.take());
    }

    // The game ends during a build, abandoned or not.
    for (bool abandoned : {false, true}) {
        Build build;
        build.start([] { std::this_thread::sleep_for(std::chrono::milliseconds(20)); return std::make_unique<Engine>(); });
        if (abandoned) build.abandon();
        build.finish();
        assert(alive == 0 && !build.busy());
    }
    puts("framegen_build ok");
}
