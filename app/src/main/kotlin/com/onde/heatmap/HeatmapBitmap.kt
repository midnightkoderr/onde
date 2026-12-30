package com.onde.heatmap

import android.graphics.Bitmap

/**
 * One pixel per grid cell. Draw it stretched over the floor plan with bilinear filtering: panning and
 * zooming then only move a texture. Opacity belongs in the paint, so that its slider needs no new
 * bitmap either.
 */
fun HeatmapLayer.toBitmap(): Bitmap =
    Bitmap.createBitmap(pixels, grid.width, grid.height, Bitmap.Config.ARGB_8888)
