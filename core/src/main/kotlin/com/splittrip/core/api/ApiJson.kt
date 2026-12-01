package com.splittrip.core.api

import kotlinx.serialization.json.Json

/**
 * The JSON configuration shared by the server and the app: unknown keys are ignored (forward compatibility),
 * null fields are omitted on output and absent nullable fields decode as null.
 */
val ApiJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}
