package com.kingmoth.server

import com.google.api.gax.rpc.NotFoundException
import com.google.cloud.secretmanager.v1.SecretManagerServiceClient
import com.google.cloud.secretmanager.v1.SecretVersionName
import org.slf4j.LoggerFactory

/** Reads secrets from Google Secret Manager. Secret values are never logged. */
class GoogleSecretSource(
    private val project: String,
) : SecretSource {
    private val client: SecretManagerServiceClient = SecretManagerServiceClient.create()
    private val log = LoggerFactory.getLogger(GoogleSecretSource::class.java)

    override fun read(name: String): String? =
        try {
            client
                .accessSecretVersion(SecretVersionName.of(project, name, "latest"))
                .payload.data
                .toStringUtf8()
        } catch (e: NotFoundException) {
            log.warn("Secret '{}' does not exist in project {}", name, project, e)
            null
        }
}
