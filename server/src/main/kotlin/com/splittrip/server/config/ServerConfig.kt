package com.splittrip.server.config

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermissions
import org.slf4j.LoggerFactory
import java.security.SecureRandom
import java.util.Base64

/** Server configuration from environment variables (SPEC 3). Every variable is optional. */
data class ServerConfig(
    val port: Int,
    val dataDir: Path,
    val jwtSecret: String,
    val ratesBaseUrl: String,
    val bcryptCost: Int,
    val seed: Boolean,
) {
    val databaseFile: Path get() = dataDir.resolve(DATABASE_FILE)

    override fun toString(): String =
        "ServerConfig(port=$port, dataDir=$dataDir, ratesBaseUrl=$ratesBaseUrl, bcryptCost=$bcryptCost, seed=$seed)"

    companion object {
        const val DATABASE_FILE = "splittrip.db"
        const val SECRET_FILE = "jwt.secret"
        const val DEFAULT_RATES_BASE_URL = "https://open.er-api.com/v6/latest/"
        private const val MIN_SECRET_LENGTH = 32

        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig {
            val port = env["PORT"]?.toIntOrNull()?.takeIf { it in 1..65_535 } ?: 8080
            val dataDir = Paths.get(env["DATA_DIR"]?.takeIf { it.isNotBlank() } ?: "./data").toAbsolutePath().normalize()
            Files.createDirectories(dataDir)
            val bcryptCost = env["BCRYPT_COST"]?.toIntOrNull()?.takeIf { it in 4..16 } ?: 12
            val envSecret = env["JWT_SECRET"]?.takeIf { it.isNotEmpty() }
            require(envSecret == null || envSecret.length >= MIN_SECRET_LENGTH) {
                "JWT_SECRET must be at least $MIN_SECRET_LENGTH characters (unset it to use $SECRET_FILE)"
            }
            return ServerConfig(
                port = port,
                dataDir = dataDir,
                jwtSecret = envSecret ?: loadOrCreateSecret(dataDir),
                ratesBaseUrl = env["RATES_BASE_URL"]?.takeIf { it.isNotBlank() } ?: DEFAULT_RATES_BASE_URL,
                bcryptCost = bcryptCost,
                seed = env["SEED"].equals("true", ignoreCase = true),
            )
        }

        /** Reads `DATA_DIR/jwt.secret`, creating it (random 256-bit secret, mode 600) on first start. */
        fun loadOrCreateSecret(dataDir: Path): String {
            val file = dataDir.resolve(SECRET_FILE)
            if (Files.exists(file)) {
                val existing = Files.readString(file).trim()
                if (existing.length >= MIN_SECRET_LENGTH) return existing
            }
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            Files.deleteIfExists(file)
            val ownerOnly = PosixFilePermissions.fromString("rw-------")
            if (file.fileSystem.supportedFileAttributeViews().contains("posix")) {
                // Created with mode 600 from the start: the secret is never world-readable, even briefly.
                Files.createFile(file, PosixFilePermissions.asFileAttribute(ownerOnly))
            } else {
                Files.createFile(file)
                LoggerFactory.getLogger(ServerConfig::class.java).warn("cannot restrict permissions of {} on this file system", file)
            }
            Files.writeString(file, secret)
            return secret
        }
    }
}
