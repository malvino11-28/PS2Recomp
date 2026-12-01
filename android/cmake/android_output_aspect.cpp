#include "runtime/host_display.h"

// The Android raylib backend uses the guest image's native aspect ratio.
float HostDisplay::outputAspect()
{
    return 0.0f;
}
