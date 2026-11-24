package com.kingmoth.server

import com.kingmoth.protocol.DeletionDto
import com.kingmoth.protocol.ErrorDto
import com.kingmoth.protocol.LoginRequest
import com.kingmoth.protocol.RefreshRequest
import com.kingmoth.protocol.RegisterRequest
import com.kingmoth.protocol.TokensDto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.time.Duration

class AccountsTest :
    FunSpec({
        test("registration enforces the username rules and case-insensitive uniqueness") {
            TestServer.run {
                val client = jsonClient()

                suspend fun register(name: String) =
                    client.post("/auth/register") {
                        contentType(ContentType.Application.Json)
                        setBody(RegisterRequest(name, "correct horse battery", "Africa/Lagos"))
                    }
                // The first call also starts the application and migrates the schema; time a warm registration.
                register("warm_up").status shouldBe HttpStatusCode.Created
                val started = System.nanoTime()
                register("Moth_King").status shouldBe HttpStatusCode.Created
                Duration.ofNanos(System.nanoTime() - started).toMillis() shouldBeLessThanOrEqual 3_000
                register("moth_king").body<ErrorDto>().code shouldBe "username_taken"
                register("ab").body<ErrorDto>().code shouldBe "username_too_short"
                register("a".repeat(21)).body<ErrorDto>().code shouldBe "username_too_long"
                register("bad name!").body<ErrorDto>().code shouldBe "username_characters"
            }
        }

        test("login, refresh rotation and wrong passwords") {
            TestServer.run {
                val client = jsonClient()
                val name = "login_${System.nanoTime() % 100_000}"
                client.post("/auth/register") {
                    contentType(ContentType.Application.Json)
                    setBody(RegisterRequest(name, "correct horse battery", "UTC"))
                }
                val bad =
                    client.post("/auth/login") {
                        contentType(ContentType.Application.Json)
                        setBody(LoginRequest(name, "wrong password"))
                    }
                bad.status shouldBe HttpStatusCode.Unauthorized
                val tokens =
                    client
                        .post("/auth/login") {
                            contentType(ContentType.Application.Json)
                            setBody(LoginRequest(name.uppercase(), "correct horse battery"))
                        }.body<TokensDto>()
                val refreshed =
                    client.post("/auth/refresh") {
                        contentType(ContentType.Application.Json)
                        setBody(RefreshRequest(tokens.refreshToken))
                    }
                refreshed.status shouldBe HttpStatusCode.OK
                // A refresh token works once.
                client
                    .post("/auth/refresh") {
                        contentType(ContentType.Application.Json)
                        setBody(RefreshRequest(tokens.refreshToken))
                    }.status shouldBe HttpStatusCode.Unauthorized
            }
        }

        test("account deletion schedules removal within 30 days and signs out every device at once") {
            TestServer.run { services ->
                val client = jsonClient()
                val phone = client.newPlayer()
                val tablet =
                    client
                        .post("/auth/refresh") {
                            contentType(ContentType.Application.Json)
                            setBody(RefreshRequest(phone.refreshToken))
                        }.body<TokensDto>()
                val before = System.currentTimeMillis()
                val deletion = client.delete("/account") { bearerAuth(phone.accessToken) }.body<DeletionDto>()
                (deletion.scheduledAtMs - before <= Duration.ofDays(30).toMillis() + 5_000) shouldBe true
                client.get("/stats?scope=lifetime") { bearerAuth(tablet.accessToken) }.status shouldBe
                    HttpStatusCode.Unauthorized
                client
                    .post("/auth/refresh") {
                        contentType(ContentType.Application.Json)
                        setBody(RefreshRequest(tablet.refreshToken))
                    }.status shouldBe HttpStatusCode.Unauthorized
                services.auth.accounts.runDeletions() shouldBe 0
            }
        }
    })
