package com.onde.plan

import androidx.compose.ui.graphics.ImageBitmap

sealed interface FloorPlan {
    class Image(val bitmap: ImageBitmap) : FloorPlan

    class Drawing(val sketch: Sketch) : FloorPlan
}
