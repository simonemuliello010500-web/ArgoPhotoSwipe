package com.argo.photoswipe

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

/** Configura Coil per mostrare anche le anteprime dei video. Tutto resta sul dispositivo. */
class ArgoApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(false)
            .build()
}
