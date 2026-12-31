package ru.zpotify.core.network

import io.grpc.ManagedChannel
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import ru.zpotify.api.grpc.Auth
import ru.zpotify.api.grpc.AuthAPIGrpcKt.AuthAPICoroutineStub
import ru.zpotify.api.grpc.AuthData
import ru.zpotify.api.grpc.AuthMethods
import ru.zpotify.api.grpc.GetAuthMethods
import ru.zpotify.api.grpc.Logout
import ru.zpotify.api.grpc.Refresh
import ru.zpotify.core.data.Session
import ru.zpotify.core.data.SessionRejectedException
import java.util.concurrent.TimeUnit

class GrpcAuthApi(
    channel: ManagedChannel,
) : AuthApi {
    private val stub = AuthAPICoroutineStub(channel)

    override suspend fun getAuthMethods(): AuthMethodsInfo {
        val request = GetAuthMethods.Request.getDefaultInstance()
        val response = rpc().getAuthMethods(request)
        return response.toAuthMethodsInfo()
    }

    override suspend fun authenticate(
        username: String,
        password: String,
    ): Session {
        val credentials =
            Auth.LogPass
                .newBuilder()
                .setLogin(username)
                .setPassword(password)
                .build()
        val request =
            Auth.Request
                .newBuilder()
                .setLogPass(credentials)
                .build()
        return rpc().auth(request).requireSession()
    }

    override suspend fun authenticateTelegram(idToken: String): Session {
        val oauth =
            Auth.TelegramOAuth
                .newBuilder()
                .setIdToken(idToken)
                .build()
        val request =
            Auth.Request
                .newBuilder()
                .setTelegramOauth(oauth)
                .build()
        return rpc().auth(request).requireSession()
    }

    override suspend fun refresh(refreshToken: String): Session {
        val request =
            Refresh.Request
                .newBuilder()
                .setRefreshToken(refreshToken)
                .build()
        return try {
            rpc().refreshToken(request).requireSession()
        } catch (error: StatusException) {
            if (error.status.code == Status.Code.UNAUTHENTICATED) {
                throw SessionRejectedException()
            }
            throw error
        } catch (error: StatusRuntimeException) {
            if (error.status.code == Status.Code.UNAUTHENTICATED) {
                throw SessionRejectedException()
            }
            throw error
        } catch (_: IllegalArgumentException) {
            throw SessionRejectedException()
        }
    }

    private fun rpc(): AuthAPICoroutineStub = stub.withDeadlineAfter(RPC_DEADLINE_SECONDS, TimeUnit.SECONDS)

    private fun Auth.Response.requireSession(): Session = authData.toSession()

    private fun Refresh.Response.requireSession(): Session = authData.toSession()

    private fun AuthData.toSession(): Session {
        require(accessToken.isNotBlank() && refreshToken.isNotBlank())
        require(hasAccessExpiresAt() && hasRefreshExpiresAt())
        val session =
            Session(
                accessToken = accessToken,
                refreshToken = refreshToken,
                accessExpiresAtMillis = accessExpiresAt.toEpochMillis(),
                refreshExpiresAtMillis = refreshExpiresAt.toEpochMillis(),
            )
        require(session.accessExpiresAtMillis > 0 && session.refreshExpiresAtMillis > 0)
        return session
    }

    private fun com.google.protobuf.Timestamp.toEpochMillis(): Long =
        Math.addExact(TimeUnit.SECONDS.toMillis(seconds), TimeUnit.NANOSECONDS.toMillis(nanos.toLong()))
}

class GrpcLogoutApi(
    channel: ManagedChannel,
    private val authenticatedCall: AuthenticatedCall,
) : LogoutApi {
    private val stub = AuthAPICoroutineStub(channel)

    override suspend fun logout() {
        val request = Logout.Request.getDefaultInstance()
        authenticatedCall.execute(stub, request) { client, req, headers ->
            client.logout(req, headers)
        }
    }
}

internal fun GetAuthMethods.Response.toAuthMethodsInfo(): AuthMethodsInfo {
    val clientId = telegramBotId.takeIf(String::isNotBlank)
    if (authMethodsList.isEmpty()) {
        val legacyMethods = if (clientId == null) emptySet() else setOf(AuthMethod.Telegram)
        return AuthMethodsInfo(methods = legacyMethods, telegramClientId = clientId)
    }
    val methods =
        authMethodsList
            .mapNotNull { method ->
                when (method) {
                    AuthMethods.AuthMethod_Offline -> AuthMethod.Password
                    AuthMethods.AuthMethod_Telegram -> AuthMethod.Telegram
                    AuthMethods.AuthMethod_Email -> AuthMethod.Email
                    AuthMethods.AuthMethod_Google -> AuthMethod.Google
                    AuthMethods.AuthMethod_Apple -> AuthMethod.Apple
                    else -> null
                }
            }.toCollection(linkedSetOf())
    return AuthMethodsInfo(
        methods = methods,
        telegramClientId = clientId,
    )
}
