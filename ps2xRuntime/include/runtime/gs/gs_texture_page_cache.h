#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace GSMem
{
    class TexturePageCache
    {
    public:
        static constexpr uint32_t kPageSize = 8192u;

        void Invalidate() noexcept
        {
            m_pageBase = UINT32_MAX;
        }

        // byteAddress is the wrapped, swizzled VRAM address. The returned
        // pointer is valid only until the next miss or invalidation.
        const uint8_t* Resolve(const uint8_t* vram, uint32_t byteAddress) noexcept
        {
            const uint32_t pageBase = byteAddress & ~(kPageSize - 1u);
            if (m_pageBase != pageBase)
            {
                std::memcpy(m_bytes.data(), vram + pageBase, kPageSize);
                m_pageBase = pageBase;
            }
            return m_bytes.data() + (byteAddress & (kPageSize - 1u));
        }

        // The four reads are consecutive, with no intervening VRAM writes.
        std::array<uint8_t, 4> ReadFourBytes(const uint8_t* vram,
                                             const std::array<uint32_t, 4>& addresses) noexcept
        {
            constexpr uint32_t pageMask = ~(kPageSize - 1u);
            const uint32_t firstPage = addresses[0] & pageMask;
            const uint32_t others = (addresses[0] ^ addresses[1]) |
                                    (addresses[0] ^ addresses[2]) |
                                    (addresses[0] ^ addresses[3]);
            if ((others & pageMask) == 0)
            {
                const uint8_t* page = Resolve(vram, firstPage);
                return {page[addresses[0] - firstPage], page[addresses[1] - firstPage],
                        page[addresses[2] - firstPage], page[addresses[3] - firstPage]};
            }

            // Only the initial cache hits can see old bytes. After the first
            // miss, intermediate pages would be fresh copies of the same VRAM.
            std::array<uint8_t, 4> values{};
            size_t i = 0;
            while (i < addresses.size() && (addresses[i] & pageMask) == m_pageBase)
            {
                values[i] = m_bytes[addresses[i] & (kPageSize - 1u)];
                ++i;
            }
            for (; i < addresses.size(); ++i)
                values[i] = vram[addresses[i]];

            Invalidate();
            Resolve(vram, addresses.back());
            return values;
        }

    private:
        alignas(64) std::array<uint8_t, kPageSize> m_bytes{};
        uint32_t m_pageBase = UINT32_MAX;
    };
}
