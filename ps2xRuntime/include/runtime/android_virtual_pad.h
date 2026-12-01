#pragma once

#include <mutex>

namespace ps2x::input
{
    struct VirtualPadSample
    {
        float x = 0.0f;
        float y = 0.0f;
        bool stick = false;
        unsigned buttons = 0;
    };

    class VirtualPad
    {
    public:
        void update(VirtualPadSample sample)
        {
            std::lock_guard lock(m_mutex);
            m_pending |= sample.buttons & ~m_held.buttons;
            m_held = sample;
        }

        VirtualPadSample read()
        {
            std::lock_guard lock(m_mutex);
            VirtualPadSample result = m_held;
            // Keep a short tap until the guest reads the pad, even at low guest VSync.
            result.buttons |= m_pending;
            m_pending = 0;
            return result;
        }

        void reset()
        {
            std::lock_guard lock(m_mutex);
            m_held = {};
            m_pending = 0;
        }

    private:
        std::mutex m_mutex;
        VirtualPadSample m_held;
        unsigned m_pending = 0;
    };
}
