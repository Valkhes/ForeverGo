#include "framegen_report.h"

#include <android/log.h>

#include <cstdarg>
#include <cstdio>

static constexpr size_t kMaxLines = 64;

void FramegenReport::line(const char* format, ...) {
    char text[768];
    va_list args;
    va_start(args, format);
    vsnprintf(text, sizeof(text), format, args);
    va_end(args);

    __android_log_write(ANDROID_LOG_INFO, "FrameGen", text);

    std::lock_guard<std::mutex> lock(mutex_);
    lines_.emplace_back(text);
    if (lines_.size() > kMaxLines) lines_.pop_front();
}

std::string FramegenReport::take() {
    std::lock_guard<std::mutex> lock(mutex_);
    std::string all;
    for (const auto& text : lines_) all += text + "\n";
    lines_.clear();
    return all;
}
