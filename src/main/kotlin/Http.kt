package com.kaloo.backend

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.cors.routing.*

fun Application.configureHttp() {
    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Patch)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowNonSimpleContentTypes = true

        allowHost("kaloo-frontend.onrender.com", schemes = listOf("https"))
        allowHost("localhost:8080")
    }

    intercept(ApplicationCallPipeline.Plugins) {
        call.response.headers.append(HttpHeaders.CacheControl, "no-transform")
        proceed()
    }
}