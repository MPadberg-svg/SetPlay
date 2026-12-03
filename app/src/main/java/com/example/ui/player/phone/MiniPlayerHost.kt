package com.example.ui.player.phone

/**
 * Snapped corner state for the Phone in-app floating mini-player (ADR-016).
 * Persisted via `rememberSaveable` so screen rotation or mini-player size toggling
 * keeps the user's chosen corner instead of resetting raw pixel offsets.
 */
enum class MiniPlayerCorner {
    TOP_START,
    TOP_END,
    BOTTOM_START,
    BOTTOM_END
}

object MiniPlayerHost {

    data class CornerOffsetPx(
        val xPx: Float,
        val yPx: Float
    )

    /**
     * Resolves the nearest [MiniPlayerCorner] from the mini-player's top-left offset
     * `(currentX, currentY)` when a drag gesture finishes.
     */
    fun nearestCorner(
        currentX: Float,
        currentY: Float,
        pipWidthPx: Float,
        pipHeightPx: Float,
        containerWidthPx: Float,
        containerHeightPx: Float
    ): MiniPlayerCorner {
        val centerX = currentX + (pipWidthPx * 0.5f)
        val centerY = currentY + (pipHeightPx * 0.5f)
        val isRightHalf = centerX >= (containerWidthPx * 0.5f)
        val isBottomHalf = centerY >= (containerHeightPx * 0.5f)

        return when {
            !isRightHalf && !isBottomHalf -> MiniPlayerCorner.TOP_START
            isRightHalf && !isBottomHalf -> MiniPlayerCorner.TOP_END
            !isRightHalf && isBottomHalf -> MiniPlayerCorner.BOTTOM_START
            else -> MiniPlayerCorner.BOTTOM_END
        }
    }

    /**
     * Computes the exact `(xPx, yPx)` top-left offset for a given [corner] inside
     * `(containerWidthPx, containerHeightPx)` with [marginPx] padding.
     */
    fun resolveCornerOffsetPx(
        corner: MiniPlayerCorner,
        pipWidthPx: Float,
        pipHeightPx: Float,
        containerWidthPx: Float,
        containerHeightPx: Float,
        marginPx: Float
    ): CornerOffsetPx {
        val safeMinX = marginPx.coerceAtLeast(0f)
        val safeMinY = marginPx.coerceAtLeast(0f)
        val safeMaxX = (containerWidthPx - pipWidthPx - marginPx).coerceAtLeast(safeMinX)
        val safeMaxY = (containerHeightPx - pipHeightPx - marginPx).coerceAtLeast(safeMinY)

        return when (corner) {
            MiniPlayerCorner.TOP_START -> CornerOffsetPx(safeMinX, safeMinY)
            MiniPlayerCorner.TOP_END -> CornerOffsetPx(safeMaxX, safeMinY)
            MiniPlayerCorner.BOTTOM_START -> CornerOffsetPx(safeMinX, safeMaxY)
            MiniPlayerCorner.BOTTOM_END -> CornerOffsetPx(safeMaxX, safeMaxY)
        }
    }
}
