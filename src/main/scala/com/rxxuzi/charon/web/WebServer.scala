package com.rxxuzi.charon.web

import cats.effect.*
import cats.implicits.*
import com.comcast.ip4s.*
import org.http4s.*
import org.http4s.dsl.io.*
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.headers.`Content-Type`
import org.http4s.headers.`Content-Disposition`
import org.http4s.headers.Location
import org.http4s.multipart.Multipart
import org.http4s.server.websocket.WebSocketBuilder2
import org.http4s.websocket.WebSocketFrame
import org.typelevel.ci.CIString
import fs2.{Pipe, Stream}
import fs2.concurrent.Topic
import io.circe.syntax.*
import io.circe.parser.*

import com.rxxuzi.charon.core.{Config, MasterKey}
import com.rxxuzi.charon.chat.*
import com.rxxuzi.charon.service.{FileService, FileConstants}

import scala.concurrent.duration.*
import scala.io.Source

/**
 * HTTP and WebSocket server for Charon.
 *
 * Provides web interface for ephemeral chat rooms and file sharing.
 * Handles HTTP routes for pages, static assets, file uploads/downloads,
 * and WebSocket connections for real-time messaging.
 *
 * @param config Application configuration
 * @param roomManager In-memory room and message manager
 * @param fileService File upload/download service
 * @param masterKey User's master key for identity derivation
 * @param activeUsers Ref tracking active WebSocket users per room
 * @param i2pDestination Optional I2P destination if connected
 */
class WebServer(
  config: Config,
  roomManager: RoomManager,
  fileService: FileService,
  masterKey: String,
  activeUsers: Ref[IO, Map[String, Set[String]]],
  i2pDestination: Option[String] = None
) {

  /**
   * Parses URL-encoded form data into a Map.
   *
   * @param body URL-encoded form body (e.g., "key1=value1&key2=value2")
   * @return Map of decoded key-value pairs
   */
  private def parseForm(body: String): Map[String, String] = {
    body.split("&").flatMap { pair =>
      pair.split("=", 2) match {
        case Array(k, v) => Some(
          java.net.URLDecoder.decode(k, "UTF-8") ->
          java.net.URLDecoder.decode(v, "UTF-8")
        )
        case Array(k) => Some(java.net.URLDecoder.decode(k, "UTF-8") -> "")
        case _ => None
      }
    }.toMap
  }

  /**
   * Wraps Twirl HTML content in an HTTP response with proper content type.
   *
   * @param content Twirl HTML template output
   * @return HTTP 200 response with text/html content type
   */
  private def html(content: play.twirl.api.Html): IO[Response[IO]] = {
    Ok(content.body).map(_.withContentType(
      `Content-Type`(MediaType.text.html, Charset.`UTF-8`)
    ))
  }

  /** Routes for serving static assets (CSS, JavaScript). */
  private def staticRoutes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "static" / "styles.css" =>
      serveResource("/static/styles.css", MediaType.text.css)

    case GET -> Root / "static" / "charon.js" =>
      serveResource("/static/charon.js", MediaType.application.javascript)
  }

  /**
   * Serves a classpath resource with the specified media type.
   *
   * @param path Resource path (e.g., "/static/styles.css")
   * @param mediaType HTTP media type for the response
   * @return HTTP response with resource content or 404 if not found
   */
  private def serveResource(path: String, mediaType: MediaType): IO[Response[IO]] = {
    IO.blocking {
      Option(getClass.getResourceAsStream(path)).map { stream =>
        val content = Source.fromInputStream(stream, "UTF-8").mkString
        stream.close()
        content
      }
    }.flatMap {
      case Some(content) =>
        Ok(content).map(_.withContentType(`Content-Type`(mediaType, Charset.`UTF-8`)))
      case None =>
        NotFound(s"Resource not found: $path")
    }
  }

  /** Main HTTP routes for pages and API endpoints. */
  private def routes: HttpRoutes[IO] = HttpRoutes.of[IO] {

    case GET -> Root =>
      Found(Location(Uri.unsafeFromString("/pub")))

    case GET -> Root / "pub" =>
      for {
        rooms <- roomManager.listPublicRooms
        globalIdentity = MasterKey.deriveRoomIdentity(masterKey, "global")
        myRooms <- roomManager.getMyRooms(globalIdentity)
        resp <- html(views.html.pub(rooms, myRooms))
      } yield resp

    case GET -> Root / "new" =>
      val globalIdentity = MasterKey.deriveRoomIdentity(masterKey, "global")
      for {
        myRooms <- roomManager.getMyRooms(globalIdentity)
        resp <- html(views.html.create(myRooms))
      } yield resp

    case req @ POST -> Root / "new" =>
      for {
        body <- req.as[String]
        form = parseForm(body)
        name = form.get("name").filter(_.nonEmpty)
        ttl = form.get("ttl").flatMap(_.toLongOption).getOrElse(7200000L)
        isPublic = form.contains("public")
        ownerId = MasterKey.deriveRoomIdentity(masterKey, "owner")
        room <- roomManager.createRoom(name, isPublic, ttl.millis, ownerId)
        resp <- Found(Location(Uri.unsafeFromString(s"/r/${room.id}")))
      } yield resp

    case GET -> Root / "room" / roomId =>
      roomPage(roomId)

    case GET -> Root / "r" / roomId =>
      roomPage(roomId)

    case GET -> Root / "r" / roomId / "invite" =>
      for {
        roomOpt <- roomManager.getRoom(roomId)
        resp <- roomOpt match {
          case Some(room) if room.inviteToken.isDefined =>
            val inviteUrl = s"http://${config.webHost}:${config.webPort}/j/${room.inviteToken.get}"
            html(views.html.invite(room, inviteUrl))
          case Some(_) =>
            Found(Location(Uri.unsafeFromString(s"/r/$roomId")))
          case None =>
            NotFound("Room not found")
        }
      } yield resp

    case GET -> Root / "join" / token =>
      joinByToken(token)

    case GET -> Root / "j" / token =>
      joinByToken(token)

    case GET -> Root / "settings" =>
      val globalIdentity = MasterKey.deriveRoomIdentity(masterKey, "global")
      for {
        myRooms <- roomManager.getMyRooms(globalIdentity)
        resp <- html(views.html.settings(myRooms))
      } yield resp

    case GET -> Root / "info" =>
      val globalIdentity = MasterKey.deriveRoomIdentity(masterKey, "global")
      for {
        myRooms <- roomManager.getMyRooms(globalIdentity)
        publicRooms <- roomManager.listPublicRooms
        files <- fileService.listFiles(1000)
        resp <- html(views.html.info(
          globalIdentity = globalIdentity,
          i2pStatus = i2pDestination.map(_.take(32) + "..."),
          roomCount = publicRooms.length + myRooms.length,
          fileCount = files.length,
          dataDir = config.dataDir.toString,
          myRooms = myRooms
        ))
      } yield resp

    case GET -> Root / "files" =>
      for {
        files <- fileService.listFiles(50)
        totalFiles <- IO.pure(files.length.toLong)
        globalIdentity = MasterKey.deriveRoomIdentity(masterKey, "global")
        myRooms <- roomManager.getMyRooms(globalIdentity)
        resp <- html(views.html.files(files, totalFiles, myRooms))
      } yield resp

    case GET -> Root / "file" / fileId =>
      fileDetailPage(fileId)

    case GET -> Root / "f" / fileId =>
      fileDetailPage(fileId)

    case GET -> Root / "files" / fileId if !fileId.contains(".") =>
      fileDetailPage(fileId)

    case GET -> Root / "files" / fileId / "download" =>
      downloadFile(fileId)

    case GET -> Root / "f" / fileId / "download" =>
      downloadFile(fileId)

    case req @ POST -> Root / "files" / "upload" =>
      req.decode[Multipart[IO]] { multipart =>
        val filePart = multipart.parts.find(_.name.contains("file"))
        filePart match {
          case Some(part) =>
            val filename = part.filename.getOrElse("unnamed")
            for {
              bytes <- part.body.compile.to(Array)
              result <- if (bytes.length > FileConstants.MaxFileSize) {
                BadRequest(s"File too large. Maximum size is ${FileConstants.MaxFileSize / 1024 / 1024}MB")
              } else if (bytes.isEmpty) {
                BadRequest("No file provided or file is empty")
              } else {
                for {
                  uploadResult <- fileService.upload(filename, bytes, None)
                  r <- uploadResult match {
                    case Right(file) =>
                      Found(Location(Uri.unsafeFromString(s"/f/${file.id}")))
                    case Left(error) =>
                      BadRequest(error)
                  }
                } yield r
              }
            } yield result
          case None =>
            BadRequest("No file provided")
        }
      }
  }

  /**
   * Renders the chat room page with messages and sidebar.
   *
   * @param roomId Room identifier
   * @return Room page or 404 if room not found/expired
   */
  private def roomPage(roomId: String): IO[Response[IO]] = {
    for {
      roomOpt <- roomManager.getRoom(roomId)
      resp <- roomOpt match {
        case Some(room) =>
          for {
            messages <- roomManager.getMessages(roomId, 100)
            myIdentity = MasterKey.deriveRoomIdentity(masterKey, roomId)
            globalIdentity = MasterKey.deriveRoomIdentity(masterKey, "global")
            _ <- roomManager.joinRoom(roomId, globalIdentity)
            myRooms <- roomManager.getMyRooms(globalIdentity)
            r <- html(views.html.room(room, messages, myIdentity, myRooms))
          } yield r
        case None =>
          NotFound("Room not found or expired")
      }
    } yield resp
  }

  /**
   * Handles joining a room via invite token.
   *
   * @param token Invite token from the invite URL
   * @return Join confirmation page or 404 if invalid/expired
   */
  private def joinByToken(token: String): IO[Response[IO]] = {
    for {
      roomOpt <- roomManager.joinByInvite(token)
      resp <- roomOpt match {
        case Some(room) =>
          html(views.html.join(room))
        case None =>
          NotFound("Invalid invite or room expired")
      }
    } yield resp
  }

  /**
   * Renders the file detail page.
   *
   * @param fileId File identifier
   * @return File detail page or 404 if not found
   */
  private def fileDetailPage(fileId: String): IO[Response[IO]] = {
    for {
      fileOpt <- fileService.getFile(fileId)
      resp <- fileOpt match {
        case Some(file) => html(views.html.file(file))
        case None => NotFound("File not found")
      }
    } yield resp
  }

  /**
   * Handles file download requests.
   *
   * Reassembles chunks and verifies integrity before sending.
   *
   * @param fileId File identifier
   * @return Binary file data with Content-Disposition header, or error
   */
  private def downloadFile(fileId: String): IO[Response[IO]] = {
    for {
      fileOpt <- fileService.getFile(fileId)
      resp <- fileOpt match {
        case Some(file) =>
          for {
            dataOpt <- fileService.download(fileId)
            r <- dataOpt match {
              case Some(data) =>
                Ok(data).map(_.withHeaders(
                  `Content-Type`(MediaType.application.`octet-stream`),
                  `Content-Disposition`("attachment", Map(CIString("filename") -> file.name))
                ))
              case None =>
                InternalServerError("Failed to download file: integrity check failed")
            }
          } yield r
        case None =>
          NotFound("File not found")
      }
    } yield resp
  }

  /**
   * WebSocket routes for real-time chat messaging.
   *
   * Handles connection lifecycle, message broadcasting via Topic,
   * and user count updates.
   */
  private def wsRoutes(wsb: WebSocketBuilder2[IO]): HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "ws" / roomId / sessionToken =>
      for {
        roomOpt <- roomManager.getRoom(roomId)
        resp <- roomOpt match {
          case Some(room) =>
            for {
              topic <- Topic[IO, String]

              // Add user to active list
              _ <- activeUsers.update { m =>
                val current = m.getOrElse(roomId, Set.empty)
                m + (roomId -> (current + sessionToken))
              }

              // Broadcast user count
              broadcastUserCount = for {
                users <- activeUsers.get
                count = users.getOrElse(roomId, Set.empty).size
                msg = Map(
                  "type" -> "user_count",
                  "count" -> count.toString,
                  "max" -> room.maxParticipants.toString
                ).asJson.noSpaces
                _ <- topic.publish1(msg)
              } yield ()

              _ <- broadcastUserCount

              send: Stream[IO, WebSocketFrame] = topic.subscribe(100).map { msg =>
                WebSocketFrame.Text(msg)
              }

              receive: Pipe[IO, WebSocketFrame, Unit] = _.evalMap {
                case WebSocketFrame.Text(text, _) =>
                  parse(text).flatMap(_.as[Map[String, String]]).toOption match {
                    case Some(data) if data.get("type").contains("text") =>
                      val content = data.getOrElse("content", "")
                      if (content.nonEmpty) {
                        for {
                          msgOpt <- roomManager.addMessage(roomId, content, sessionToken, MessageType.Text)
                          _ <- msgOpt match {
                            case Some(msg) =>
                              val broadcast = Map(
                                "type" -> "message",
                                "id" -> msg.id,
                                "sender" -> ViewHelpers.shortToken(msg.senderToken),
                                "content" -> msg.content,
                                "timestamp" -> msg.timestamp.toString
                              ).asJson.noSpaces
                              topic.publish1(broadcast).void
                            case None => IO.unit
                          }
                        } yield ()
                      } else IO.unit
                    case _ => IO.unit
                  }
                case WebSocketFrame.Close(_) =>
                  for {
                    _ <- activeUsers.update { m =>
                      val current = m.getOrElse(roomId, Set.empty)
                      m + (roomId -> (current - sessionToken))
                    }
                    _ <- broadcastUserCount
                  } yield ()
                case _ => IO.unit
              }

              ws <- wsb.build(send, receive)
            } yield ws
          case None =>
            NotFound("Room not found")
        }
      } yield resp
  }

  /**
   * Starts the HTTP server as a managed Resource.
   *
   * Server binds to configured host/port and combines static, HTTP, and WebSocket routes.
   *
   * @return Resource that manages server lifecycle
   */
  def run: Resource[IO, org.http4s.server.Server] = {
    EmberServerBuilder
      .default[IO]
      .withHost(Host.fromString(config.webHost).getOrElse(ipv4"127.0.0.1"))
      .withPort(Port.fromInt(config.webPort).getOrElse(port"8080"))
      .withHttpWebSocketApp { wsb =>
        (staticRoutes <+> routes <+> wsRoutes(wsb)).orNotFound
      }
      .withErrorHandler { case _: java.io.IOException =>
        // Suppress expected WebSocket disconnection errors (browser closed tab, etc.)
        Response[IO](Status.Ok).pure[IO]
      }
      .build
  }
}

/**
 * Factory for creating WebServer instances.
 */
object WebServer {

  /**
   * Creates a new WebServer with initialized state.
   *
   * @param config Application configuration
   * @param roomManager Room management service
   * @param fileService File handling service
   * @param masterKey User's master key
   * @param i2pDestination Optional I2P destination
   * @return IO that produces a configured WebServer
   */
  def create(
    config: Config,
    roomManager: RoomManager,
    fileService: FileService,
    masterKey: String,
    i2pDestination: Option[String] = None
  ): IO[WebServer] = {
    for {
      activeUsers <- Ref.of[IO, Map[String, Set[String]]](Map.empty)
    } yield new WebServer(config, roomManager, fileService, masterKey, activeUsers, i2pDestination)
  }
}
