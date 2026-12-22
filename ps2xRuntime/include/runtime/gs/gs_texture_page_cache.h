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

        uint32_t PageBase() const noexcept { return m_pageBase; }

        bool SnapshotMatches(const uint8_t *vram) const noexcept
        {
            return m_pageBase == UINT32_MAX || std::memcmp(m_bytes.data(), vram + m_pageBase, kPageSize) == 0;
        }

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

        // The four reads are consecutive, naturally aligned, and have no intervening writes.
        template<typename T>
        std::array<T, 4> ReadFour(const uint8_t* vram, uint32_t a00, uint32_t a10,
                                  uint32_t a01, uint32_t a11) noexcept
        {
            constexpr uint32_t offsetMask = kPageSize - 1u;
            constexpr uint32_t pageMask = ~offsetMask;
            const auto load = [](const uint8_t* source)
            {
                T value;
                std::memcpy(&value, source, sizeof(value));
                return value;
            };

            const uint32_t firstPage = a00 & pageMask;
            const uint32_t pageDifferences = ((a00 ^ a10) | (a00 ^ a01) | (a00 ^ a11)) & pageMask;
            if (pageDifferences == 0)
            {
                const uint8_t* page = Resolve(vram, firstPage);
                return {load(page + (a00 & offsetMask)), load(page + (a10 & offsetMask)),
                        load(page + (a01 & offsetMask)), load(page + (a11 & offsetMask))};
            }

            // Only the hits before the first miss can see the old snapshot.
            bool onInitialPage = true;
            const auto read = [&](uint32_t address)
            {
                onInitialPage &= (address & pageMask) == m_pageBase;
                return load(onInitialPage ? m_bytes.data() + (address & offsetMask) : vram + address);
            };
            const T v00 = read(a00);
            const T v10 = read(a10);
            const T v01 = read(a01);

            // A page transition occurred, so the final page is a fresh snapshot.
            Invalidate();
            const T v11 = load(Resolve(vram, a11));
            return {v00, v10, v01, v11};
        }

    private:
        alignas(64) std::array<uint8_t, kPageSize> m_bytes{};
        uint32_t m_pageBase = UINT32_MAX;
    };
}
