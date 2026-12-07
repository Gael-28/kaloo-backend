package com.kaloo.backend

import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.response.*
import io.ktor.utils.io.*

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

    sendPipeline.intercept(ApplicationSendPipeline.After) { message ->
        if (message is OutgoingContent.ByteArrayContent) {
            val bytes = message.bytes()
            proceedWith(object : OutgoingContent.WriteChannelContent() {
                override val contentType: ContentType? = message.contentType
                override val status: HttpStatusCode? = message.status
                override val headers: Headers = message.headers

                override suspend fun writeTo(channel: ByteWriteChannel) {
                    channel.writeFully(bytes)
                }
            })
        }
    }
}