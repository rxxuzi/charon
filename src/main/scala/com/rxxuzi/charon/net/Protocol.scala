package com.rxxuzi.charon.net

import io.circe.*
import io.circe.generic.semiauto.*
import io.circe.syntax.*
import io.circe.parser.*
import com.rxxuzi.charon.model.FileInfo

/**
 * P2P message protocol for inter-node communication.
 */
sealed trait Message

object Message {

  // File messages
  case class FileAnnounce(file: FileInfo) extends Message
  case class ChunkRequest(hash: String) extends Message
  case class ChunkResponse(hash: String, data: Option[Array[Byte]]) extends Message
  case class FileSearchRequest(query: String) extends Message
  case class FileSearchResponse(files: List[FileInfo]) extends Message

  // Peer discovery
  case class PeerAnnounce(destination: String) extends Message
  case class PeerListRequest() extends Message
  case class PeerListResponse(peers: List[String]) extends Message

  // General
  case class Ping(timestamp: Long) extends Message
  case class Pong(timestamp: Long) extends Message
  case class Error(code: Int, message: String) extends Message

  given Encoder[Message] = Encoder.instance {
    case m: FileAnnounce => Json.obj("type" -> "file_announce".asJson, "file" -> m.file.asJson)
    case m: ChunkRequest => Json.obj("type" -> "chunk_request".asJson, "hash" -> m.hash.asJson)
    case m: ChunkResponse => Json.obj(
      "type" -> "chunk_response".asJson,
      "hash" -> m.hash.asJson,
      "data" -> m.data.map(java.util.Base64.getEncoder.encodeToString).asJson
    )
    case m: FileSearchRequest => Json.obj("type" -> "file_search_request".asJson, "query" -> m.query.asJson)
    case m: FileSearchResponse => Json.obj("type" -> "file_search_response".asJson, "files" -> m.files.asJson)
    case m: PeerAnnounce => Json.obj("type" -> "peer_announce".asJson, "destination" -> m.destination.asJson)
    case _: PeerListRequest => Json.obj("type" -> "peer_list_request".asJson)
    case m: PeerListResponse => Json.obj("type" -> "peer_list_response".asJson, "peers" -> m.peers.asJson)
    case m: Ping => Json.obj("type" -> "ping".asJson, "timestamp" -> m.timestamp.asJson)
    case m: Pong => Json.obj("type" -> "pong".asJson, "timestamp" -> m.timestamp.asJson)
    case m: Error => Json.obj("type" -> "error".asJson, "code" -> m.code.asJson, "message" -> m.message.asJson)
  }

  given Decoder[Message] = Decoder.instance { cursor =>
    cursor.get[String]("type").flatMap {
      case "file_announce" => cursor.get[FileInfo]("file").map(FileAnnounce.apply)
      case "chunk_request" => cursor.get[String]("hash").map(ChunkRequest.apply)
      case "chunk_response" => for {
        hash <- cursor.get[String]("hash")
        dataOpt <- cursor.get[Option[String]]("data")
      } yield ChunkResponse(hash, dataOpt.map(java.util.Base64.getDecoder.decode))
      case "file_search_request" => cursor.get[String]("query").map(FileSearchRequest.apply)
      case "file_search_response" => cursor.get[List[FileInfo]]("files").map(FileSearchResponse.apply)
      case "peer_announce" => cursor.get[String]("destination").map(PeerAnnounce.apply)
      case "peer_list_request" => Right(PeerListRequest())
      case "peer_list_response" => cursor.get[List[String]]("peers").map(PeerListResponse.apply)
      case "ping" => cursor.get[Long]("timestamp").map(Ping.apply)
      case "pong" => cursor.get[Long]("timestamp").map(Pong.apply)
      case "error" => for {
        code <- cursor.get[Int]("code")
        msg <- cursor.get[String]("message")
      } yield Error(code, msg)
      case other => Left(DecodingFailure(s"Unknown message type: $other", cursor.history))
    }
  }

  /** Encodes a message to JSON string. */
  def encode(msg: Message): String = msg.asJson.noSpaces

  /** Decodes a JSON string to a message. */
  def decode(json: String): Either[Error, Message] =
    parse(json).flatMap(_.as[Message]).left.map(e => Error(400, e.getMessage))
}
