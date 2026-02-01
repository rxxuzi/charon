package com.rxxuzi.charon.chat

import cats.effect.IO
import java.security.{MessageDigest, SecureRandom}
import java.util.Base64

/**
 * Generates tokens for session identification, room IDs, and invitations.
 *
 * Note: For consistent room-specific identity, use [[com.rxxuzi.charon.core.MasterKey]] instead.
 */
object SessionToken {

  private val secureRandom = new SecureRandom()

  /**
   * Generates a random session token. Each call produces a different token.
   *
   * @param destination User's I2P destination or identifier
   * @param roomId The room ID
   * @return A unique, untraceable token
   */
  def generate(destination: String, roomId: String): IO[String] = IO {
    val timestamp = System.currentTimeMillis()
    val salt = secureRandom.nextLong()
    val input = s"$destination:$roomId:$timestamp:$salt"
    val digest = MessageDigest.getInstance("SHA-256")
    val hash = digest.digest(input.getBytes("UTF-8"))
    Base64.getUrlEncoder.withoutPadding().encodeToString(hash.take(12))
  }

  /** Generates a random invite token for private rooms. */
  def generateInviteToken: IO[String] = IO {
    val bytes = new Array[Byte](16)
    secureRandom.nextBytes(bytes)
    Base64.getUrlEncoder.withoutPadding().encodeToString(bytes)
  }

  /** Generates a short random room ID. */
  def generateRoomId: IO[String] = IO {
    val bytes = new Array[Byte](8)
    secureRandom.nextBytes(bytes)
    Base64.getUrlEncoder.withoutPadding().encodeToString(bytes)
  }
}
