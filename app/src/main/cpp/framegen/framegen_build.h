#pragma once

#include <chrono>
#include <future>
#include <mutex>
#include <optional>
#include <utility>

// One build at a time on a thread of its own, which hands its result over or, when nobody wants it any more, frees it
// itself. So an abandoned build needs no later frame to clean up after it. Only one thread may use this.
template <typename T>
class FramegenBuild {
public:
    template <typename Make>
    void start(Make make) {
        unwanted_ = false;
        running_ = std::async(std::launch::async, [this, make = std::move(make)]() mutable {
            T made = make();
            std::lock_guard<std::mutex> lock(mutex_);
            if (!unwanted_) result_ = std::move(made);
        });
    }

    bool busy() const { return running_.valid() && running_.wait_for(std::chrono::seconds(0)) != std::future_status::ready; }

    // Never waits for the build.
    void abandon() {
        std::optional<T> unused;
        std::lock_guard<std::mutex> lock(mutex_);
        unwanted_ = true;
        unused.swap(result_);
    }

    std::optional<T> take() {
        std::lock_guard<std::mutex> lock(mutex_);
        return std::exchange(result_, std::nullopt);
    }

    // For the end: nothing runs or is kept after it.
    void finish() {
        if (running_.valid()) running_.wait();
        abandon();
    }

private:
    std::mutex mutex_;
    bool unwanted_ = false;
    std::optional<T> result_;
    // Last, so it is waited for before the rest goes.
    std::future<void> running_;
};
