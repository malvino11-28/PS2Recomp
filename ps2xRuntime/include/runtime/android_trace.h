#pragma once

#if defined(__ANDROID__)
#include <android/trace.h>

class AndroidTraceSection
{
public:
    explicit AndroidTraceSection(const char *name) { ATrace_beginSection(name); }
    ~AndroidTraceSection() { ATrace_endSection(); }

    AndroidTraceSection(const AndroidTraceSection &) = delete;
    AndroidTraceSection &operator=(const AndroidTraceSection &) = delete;
};
#endif
