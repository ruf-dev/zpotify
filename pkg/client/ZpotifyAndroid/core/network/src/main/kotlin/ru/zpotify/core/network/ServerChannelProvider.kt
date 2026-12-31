package ru.zpotify.core.network

import io.grpc.CallOptions
import io.grpc.ClientCall
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.MethodDescriptor
import ru.zpotify.core.data.ServerConfigStore

class ServerChannelProvider(
    private val store: ServerConfigStore,
) {
    private val lock = Any()
    private var active: Pair<NetworkConfig, ManagedChannel>? = null

    private val routingChannel: ManagedChannel by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RoutingManagedChannel(this)
    }

    fun currentConfig(): NetworkConfig = store.config.value.toNetworkConfig()

    fun currentChannel(): ManagedChannel =
        synchronized(lock) {
            val cfg = currentConfig()
            val existing = active
            if (existing != null && existing.first == cfg && !existing.second.isShutdown) {
                return existing.second
            }
            val channel = buildChannel(cfg)
            active = cfg to channel
            if (existing != null) {
                existing.second.shutdown()
            }
            channel
        }

    fun routingChannel(): ManagedChannel = routingChannel

    private fun buildChannel(cfg: NetworkConfig): ManagedChannel {
        val builder = ManagedChannelBuilder.forAddress(cfg.host, cfg.port)
        if (cfg.useTls) builder.useTransportSecurity() else builder.usePlaintext()
        return builder.build()
    }
}

internal class RoutingManagedChannel(
    private val provider: ServerChannelProvider,
) : ManagedChannel() {
    private val delegate: ManagedChannel
        get() = provider.currentChannel()

    override fun authority(): String = delegate.authority()

    override fun <RequestT, ResponseT> newCall(
        method: MethodDescriptor<RequestT, ResponseT>,
        callOptions: CallOptions,
    ): ClientCall<RequestT, ResponseT> = delegate.newCall(method, callOptions)

    override fun shutdown(): ManagedChannel {
        delegate.shutdown()
        return this
    }

    override fun shutdownNow(): ManagedChannel {
        delegate.shutdownNow()
        return this
    }

    override fun isShutdown(): Boolean = delegate.isShutdown

    override fun isTerminated(): Boolean = delegate.isTerminated

    override fun awaitTermination(
        timeout: Long,
        unit: java.util.concurrent.TimeUnit,
    ): Boolean = delegate.awaitTermination(timeout, unit)
}
