package com.mysh.turkish.data

import android.content.Context
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * Shared image pipeline: every poster request goes out with the site Referer
 * and our User-Agent, with a fixed decode size per shape and no crossfade
 * (keeps the remote scrolling smooth on TV hardware).
 */
object TvImageLoader {

    @Volatile
    private var referer: String = "https://3iskk.xyz/"

    fun setReferer(value: String) {
        referer = value.trimEnd('/') + "/"
    }

    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    val loader: ImageLoader by lazy {
        ImageLoader.Builder(appContext!!)
            .crossfade(false)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = {
                            okhttp3.OkHttpClient.Builder()
                                .addInterceptor { chain ->
                                    val req = chain.request()
                                    chain.proceed(
                                        req.newBuilder()
                                            .header("Referer", referer)
                                            .header("User-Agent", Api.USER_AGENT)
                                            .build()
                                    )
                                }
                                .build()
                        }
                    )
                )
            }
            .build()
    }

    fun request(
        context: Context,
        url: String?,
        shape: PosterShape,
    ): ImageRequest {
        val builder = ImageRequest.Builder(context)
            .data(url)
            .crossfade(false)
        when (shape) {
            PosterShape.PORTRAIT -> builder.size(300, 450)
            PosterShape.WIDE -> builder.size(480, 270)
            PosterShape.HERO -> builder.size(960, 540)
        }
        return builder.build()
    }
}

enum class PosterShape { PORTRAIT, WIDE, HERO }
