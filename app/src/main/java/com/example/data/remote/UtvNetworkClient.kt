package com.example.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object UtvNetworkClient {

    private const val USER_AGENT = "UTV-Android/1.0 (Open-Media-Client; AndroidTV)"

    private val userAgentInterceptor = Interceptor { chain ->
        val request = chain.request()
            .newBuilder()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        chain.proceed(request)
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(userAgentInterceptor)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    val internetArchiveApi: InternetArchiveApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://archive.org/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(InternetArchiveApi::class.java)
    }

    val tvMazeApi: TvMazeApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.tvmaze.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(TvMazeApi::class.java)
    }

    val nasaVideoApi: NasaVideoApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://images-api.nasa.gov/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(NasaVideoApi::class.java)
    }

    val wikimediaCommonsApi: WikimediaCommonsApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://commons.wikimedia.org/w/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(WikimediaCommonsApi::class.java)
    }

    val blenderPeerTubeApi: PeerTubeApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://video.blender.org/api/v1/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(PeerTubeApi::class.java)
    }

    val sepiaSearchApi: PeerTubeApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://sepiasearch.org/api/v1/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(PeerTubeApi::class.java)
    }

    val tmdbAuthInterceptor: com.example.data.tmdb.TmdbAuthInterceptor by lazy {
        com.example.data.tmdb.TmdbAuthInterceptor()
    }

    val tmdbOkHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .addInterceptor(tmdbAuthInterceptor)
            .build()
    }

    val tmdbApi: com.example.data.tmdb.TmdbApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/3/")
            .client(tmdbOkHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.example.data.tmdb.TmdbApi::class.java)
    }
}
