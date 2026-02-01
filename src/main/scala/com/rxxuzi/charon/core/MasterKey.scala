package com.rxxuzi.charon.core

import cats.effect.IO
import java.nio.file.{Files, Path}
import java.security.{MessageDigest, SecureRandom}
import java.util.Base64

/**
 * Master key management for consistent room identities.
 *
 * The master key is stored at ~/.charon/identity.key and used to derive
 * room-specific identities that are:
 * - Consistent within the same room (prevents impersonation)
 * - Different across rooms (preserves privacy)
 */
object MasterKey {
  private val keyPath: Path = Path.of(System.getProperty("user.home"), ".charon", "identity.key")

  /**
   * Get or create the master key.
   * If the key file doesn't exist, generates a new 256-bit random key.
   */
  def getOrCreate: IO[String] = IO {
    if (Files.exists(keyPath)) {
      Files.readString(keyPath).trim
    } else {
      val random = new SecureRandom()
      val bytes = new Array[Byte](32) // 256 bits
      random.nextBytes(bytes)
      val key = Base64.getUrlEncoder.withoutPadding().encodeToString(bytes)

      Files.createDirectories(keyPath.getParent)
      Files.writeString(keyPath, key)
      key
    }
  }

  /**
   * Derive a room-specific identity from the master key and room ID.
   *
   * @param masterKey The master key
   * @param roomId The room ID
   * @return A consistent, room-specific identity (11 chars)
   */
  def deriveRoomIdentity(masterKey: String, roomId: String): String = {
    val input = s"$masterKey:$roomId"
    val hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes("UTF-8"))
    Base64.getUrlEncoder.withoutPadding().encodeToString(hash.take(8))
  }

  /**
   * Get short display version of identity (first 8 chars)
   */
  def shortIdentity(identity: String): String = {
    identity.take(8)
  }
}
