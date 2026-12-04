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

    /**
     * Computes the exact `(xPx, yPx)` top-left offset for a given [corner] inside
     * `(containerWidthPx, containerHeightPx)` respecting [topInsetPx] and [bottomInsetPx]
     * so the mini-player never overlaps the top app bar, search bar, or bottom navigation bar.
     */
    fun resolveSafeCornerOffsetPx(
        corner: MiniPlayerCorner,
        pipWidthPx: Float,
        pipHeightPx: Float,
        containerWidthPx: Float,
        containerHeightPx: Float,
        marginPx: Float,
        topInsetPx: Float,
        bottomInsetPx: Float
    ): CornerOffsetPx {
        val safeMinX = marginPx.coerceAtLeast(0f)
        val safeMaxX = (containerWidthPx - pipWidthPx - marginPx).coerceAtLeast(safeMinX)
        val safeMinY = (topInsetPx + marginPx).coerceAtLeast(0f)
        val safeMaxY = (containerHeightPx - bottomInsetPx - pipHeightPx - marginPx).coerceAtLeast(safeMinY)

        return when (corner) {
            MiniPlayerCorner.TOP_START -> CornerOffsetPx(safeMinX, safeMinY)
            MiniPlayerCorner.TOP_END -> CornerOffsetPx(safeMaxX, safeMinY)
            MiniPlayerCorner.BOTTOM_START -> CornerOffsetPx(safeMinX, safeMaxY)
            MiniPlayerCorner.BOTTOM_END -> CornerOffsetPx(safeMaxX, safeMaxY)
        }
    }

    /**
     * Projects `(currentX, currentY)` forward by 120ms of `(velocityXPxPerSec, velocityYPxPerSec)`
     * into [nearestCorner] so quick flicks snap naturally to the intended corner.
     */
    fun resolveCornerWithVelocity(
        currentX: Float,
        currentY: Float,
        velocityXPxPerSec: Float,
        velocityYPxPerSec: Float,
        pipWidthPx: Float,
        pipHeightPx: Float,
        containerWidthPx: Float,
        containerHeightPx: Float
    ): MiniPlayerCorner {
        val projectedX = currentX + (velocityXPxPerSec * 0.12f)
        val projectedY = currentY + (velocityYPxPerSec * 0.12f)
        return nearestCorner(
            currentX = projectedX,
            currentY = projectedY,
            pipWidthPx = pipWidthPx,
            pipHeightPx = pipHeightPx,
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx
        )
    }

    /**
     * Returns true when horizontal fling velocity exceeds `1200f * density` toward the nearest
     * horizontal edge OR the card is dragged more than `pipWidthPx * 0.45f` past the left/right
     * container edge.
     */
    fun shouldFlingDismiss(
        currentX: Float,
        velocityXPxPerSec: Float,
        pipWidthPx: Float,
        containerWidthPx: Float,
        density: Float
    ): Boolean {
        val safeDensity = density.coerceAtLeast(0.5f)
        val flingThresholdPxPerSec = 1200f * safeDensity
        val centerX = currentX + (pipWidthPx * 0.5f)
        val isRightHalf = centerX >= (containerWidthPx * 0.5f)

        val isFastEdgeFling = if (isRightHalf) {
            velocityXPxPerSec > flingThresholdPxPerSec
        } else {
            velocityXPxPerSec < -flingThresholdPxPerSec
        }

        val edgeOverdragThreshold = pipWidthPx * 0.45f
        val isDraggedPastLeftEdge = currentX < -edgeOverdragThreshold
        val isDraggedPastRightEdge = (currentX + pipWidthPx) > (containerWidthPx + edgeOverdragThreshold)

        return isFastEdgeFling || isDraggedPastLeftEdge || isDraggedPastRightEdge
    }
}
