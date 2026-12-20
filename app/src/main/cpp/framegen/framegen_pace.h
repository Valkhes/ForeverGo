#pragma once

#include "framegen_engine.h"

#include "../lsfg/lsfg_pacer.hpp"

#include <algorithm>

// ZeroFG and WFG on the pacer LSFG already uses, so all three make frames by the same rule.
class FramegenPace {
public:
    void configure(const FramegenConfig& c) { pacer_.SetConfig({c.multiplier, c.targetRate, c.refreshRate}); }

    void setRefreshRate(float hz) {
        auto config = pacer_.Config();
        config.refresh_rate = hz;
        pacer_.SetConfig(config);
    }

    uint32_t plan(const FramegenLimits& limits, uint32_t capacity, uint64_t sourceFrames) {
        const auto plan = pacer_.Plan(std::min(capacity, limits.maxGenerations), sourceFrames);
        return plan.warm ? (uint32_t)plan.generations : 0;
    }

    void reset() { pacer_.Reset(); }

private:
    lsfg::LsfgPacer pacer_;
};
