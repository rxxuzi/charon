package com.rxxuzi.charon.chat

import io.circe.{Encoder, Decoder}
import io.circe.generic.semiauto.*

/**
 * Type of message content.
 */
enum MessageType {
  case Text
  case FileKey(fileId: String, decryptionKey: String)
  case System
}

object MessageType {
  given Encoder[MessageType] = Encoder.instance {
    case Text => io.circe.Json.fromString("text")
    case FileKey(fid, key) => io.circe.Json.obj(
      "type" -> io.circe.Json.fromString("file_key"),
      "fileId" -> io.circe.Json.fromString(fid),
      "key" -> io.circe.Json.fromString(key)
    )
    case System => io.circe.Json.fromString("system")
  }

  given Decoder[MessageType] = Decoder.instance { cursor =>
    cursor.as[String].map {
      case "text" => Text
      case "system" => System
      case _ => Text
    }.orElse {
      for {
        _ <- cursor.get[String]("type")
        fid <- cursor.get[String]("fileId")
        key <- cursor.get[String]("key")
      } yield FileKey(fid, key)
    }
  }
}

/**
 * A chat message within a room.
 *
 * @param id Unique message identifier
 * @param roomId The room this message belongs to
 * @param content Message text content
 * @param senderToken Sender's room-specific identity
 * @param timestamp Creation time in milliseconds
 * @param expiresAt Expiration time in milliseconds
 * @param messageType Type of message content
 */
case class Message(
  id: String,
  roomId: String,
  content: String,
  senderToken: String,
  timestamp: Long,
  expiresAt: Long,
  messageType: MessageType
)

object Message {
  given Encoder[Message] = deriveEncoder[Message]
  given Decoder[Message] = deriveDecoder[Message]
}

/**
 * A chat room. Messages are stored separately for memory efficiency.
 *
 * @param id Unique room identifier
 * @param name Optional room name
 * @param createdAt Creation time in milliseconds
 * @param expiresAt Expiration time in milliseconds
 * @param maxParticipants Maximum number of participants
 * @param maxMessages Maximum messages to retain (oldest are dropped)
 * @param isPublic Whether the room is listed publicly
 * @param inviteToken Token for private room invitations
 */
case class Room(
  id: String,
  name: Option[String],
  createdAt: Long,
  expiresAt: Long,
  maxParticipants: Int,
  maxMessages: Int,
  isPublic: Boolean,
  inviteToken: Option[String]
)

object Room {
  given Encoder[Room] = deriveEncoder[Room]
  given Decoder[Room] = deriveDecoder[Room]

  val DefaultMaxParticipants: Int = 50
  val DefaultMaxMessages: Int = 500
}

/**
 * A user session within a room.
 *
 * @param token Session token (room-specific identity)
 * @param roomId The room this session belongs to
 * @param createdAt Session creation time
 * @param displayName Optional user-chosen display name
 */
case class Session(
  token: String,
  roomId: String,
  createdAt: Long,
  displayName: Option[String]
)

object Session {
  given Encoder[Session] = deriveEncoder[Session]
  given Decoder[Session] = deriveDecoder[Session]
}

/**
 * A file with time-to-live and download limits.
 *
 * @param id Unique file identifier
 * @param name Original filename
 * @param size File size in bytes
 * @param hash SHA-256 hash for integrity verification
 * @param chunkCount Number of chunks
 * @param uploadedAt Upload time in milliseconds
 * @param expiresAt Expiration time in milliseconds
 * @param downloadCount Current download count
 * @param maxDownloads Optional download limit
 */
case class EphemeralFile(
  id: String,
  name: String,
  size: Long,
  hash: String,
  chunkCount: Int,
  uploadedAt: Long,
  expiresAt: Long,
  downloadCount: Int,
  maxDownloads: Option[Int]
)

object EphemeralFile {
  given Encoder[EphemeralFile] = deriveEncoder[EphemeralFile]
  given Decoder[EphemeralFile] = deriveDecoder[EphemeralFile]

  /** Default time-to-live: 2 hours */
  val DefaultTTL: Long = 2 * 60 * 60 * 1000
}
