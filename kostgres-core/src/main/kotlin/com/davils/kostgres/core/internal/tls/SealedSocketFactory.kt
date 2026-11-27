/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.kostgres.core.internal.tls

import java.net.InetAddress
import java.net.Socket
import java.util.Properties
import javax.net.ssl.SSLSocketFactory

internal class SealedSocketFactory(properties: Properties) : SSLSocketFactory() {
    private val delegate: SSLSocketFactory = factoryOf(properties.getProperty(TOKEN_PROPERTY))

    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket =
        delegate.createSocket(socket, host, port, autoClose)

    override fun createSocket(host: String, port: Int): Socket = delegate.createSocket(host, port)

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        delegate.createSocket(host, port, localHost, localPort)

    override fun createSocket(host: InetAddress, port: Int): Socket = delegate.createSocket(host, port)

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        delegate.createSocket(address, port, localAddress, localPort)

    companion object {
        const val TOKEN_PROPERTY: String = "kostgresTlsToken"
        private const val UNREGISTERED: String = "The TLS context of this connection is not registered"

        private fun factoryOf(token: String?): SSLSocketFactory {
            val context = token?.let(SocketFactoryRegistry::resolve) ?: throw IllegalStateException(UNREGISTERED)
            return context.socketFactory()
        }
    }
}
