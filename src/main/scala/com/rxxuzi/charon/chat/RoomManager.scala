package com.rxxuzi.charon.chat

import cats.effect.{IO, Ref}
import cats.implicits.*
import com.rxxuzi.charon.storage.RoomRepository
import scala.concurrent.duration.*
import java.util.UUID

/**
 * Manager for chat rooms.
 *
 * Room metadata is persisted to SQLite for restart recovery.
 * Messages are kept in-memory only (ephemeral by design).
 */
class RoomManager private (
  rooms: Ref[IO, Map[String, Room]],
  messages: Ref[IO, Map[String, Vector[Message]]],
  repo: RoomRepository
) {

  /**
   * Creates a new chat room.
   *
   * @param name Optional room name
   * @param isPublic If true, room appears in public listing
   * @param ttl Time until room expires
   * @param ownerId Creator's visitor ID
   * @param maxParticipants Maximum concurrent participants
   * @param maxMessages Maximum messages to retain
   * @return The created room
   */
  def createRoom(
    name: Option[String],
    isPublic: Boolean,
    ttl: FiniteDuration,
    ownerId: String,
    maxParticipants: Int = Room.DefaultMaxParticipants,
    maxMessages: Int = Room.DefaultMaxMessages
  ): IO[Room] = {
    for {
      roomId <- SessionToken.generateRoomId
      inviteToken <- if (isPublic) IO.pure(None) else SessionToken.generateInviteToken.map(Some(_))
      now <- IO(System.currentTimeMillis())
      room = Room(
        id = roomId,
        name = name,
        createdAt = now,
        expiresAt = now + ttl.toMillis,
        maxParticipants = maxParticipants,
        maxMessages = maxMessages,
        isPublic = isPublic,
        inviteToken = inviteToken
      )
      _ <- repo.save(room, ownerId)
      _ <- repo.addMember(roomId, ownerId)
      _ <- rooms.update(_ + (roomId -> room))
      _ <- messages.update(_ + (roomId -> Vector.empty))
    } yield room
  }

  /** Gets a room by ID. */
  def getRoom(roomId: String): IO[Option[Room]] =
    rooms.get.map(_.get(roomId))

  /** Lists all public rooms, sorted by creation time (newest first). */
  def listPublicRooms: IO[List[Room]] =
    rooms.get.map(_.values.filter(_.isPublic).toList.sortBy(-_.createdAt))

  /** Finds a room by its invite token. */
  def joinByInvite(token: String): IO[Option[Room]] =
    rooms.get.map(_.values.find(_.inviteToken.contains(token)))

  /**
   * Joins a visitor to a room.
   * Records membership in DB for sidebar display.
   */
  def joinRoom(roomId: String, visitorId: String): IO[Boolean] = {
    for {
      roomOpt <- getRoom(roomId)
      result <- roomOpt match {
        case Some(_) =>
          repo.addMember(roomId, visitorId).as(true)
        case None =>
          IO.pure(false)
      }
    } yield result
  }

  /** Gets rooms that a visitor has joined. */
  def getMyRooms(visitorId: String): IO[List[Room]] =
    repo.getRoomsForVisitor(visitorId)

  /** Deletes a room and all its messages. */
  def deleteRoom(roomId: String): IO[Boolean] =
    for {
      existed <- rooms.modify { m =>
        if (m.contains(roomId)) (m - roomId, true)
        else (m, false)
      }
      _ <- if (existed) repo.delete(roomId) else IO.unit
      _ <- messages.update(_ - roomId)
    } yield existed

  /**
   * Adds a message to a room.
   *
   * @param roomId Target room
   * @param content Message text
   * @param senderToken Sender's identity
   * @param msgType Type of message
   * @param ttl Message time-to-live
   * @return The created message, or None if room doesn't exist
   */
  def addMessage(
    roomId: String,
    content: String,
    senderToken: String,
    msgType: MessageType,
    ttl: FiniteDuration = 2.hours
  ): IO[Option[Message]] = {
    for {
      roomOpt <- getRoom(roomId)
      result <- roomOpt match {
        case Some(room) =>
          for {
            now <- IO(System.currentTimeMillis())
            msg = Message(
              id = UUID.randomUUID().toString,
              roomId = roomId,
              content = content,
              senderToken = senderToken,
              timestamp = now,
              expiresAt = now + ttl.toMillis,
              messageType = msgType
            )
            _ <- messages.update { m =>
              val current = m.getOrElse(roomId, Vector.empty)
              val updated = current :+ msg
              val trimmed = if (updated.length > room.maxMessages) {
                updated.drop(updated.length - room.maxMessages)
              } else updated
              m + (roomId -> trimmed)
            }
          } yield Some(msg)
        case None =>
          IO.pure(None)
      }
    } yield result
  }

  /** Gets recent messages from a room. */
  def getMessages(roomId: String, limit: Int = 100): IO[List[Message]] =
    messages.get.map { m =>
      m.getOrElse(roomId, Vector.empty).takeRight(limit).toList
    }

  /**
   * Removes expired rooms from memory and database.
   * @return Number of rooms removed
   */
  def cleanExpired: IO[Int] = {
    for {
      now <- IO(System.currentTimeMillis())
      removed <- rooms.modify { m =>
        val (expired, valid) = m.partition { case (_, room) => room.expiresAt < now }
        (valid, expired.keys.toList)
      }
      _ <- removed.traverse(roomId => messages.update(_ - roomId))
      _ <- repo.deleteExpired()
    } yield removed.length
  }

  /**
   * Removes expired messages within active rooms.
   * @return Number of messages removed
   */
  def cleanExpiredMessages: IO[Int] = {
    for {
      now <- IO(System.currentTimeMillis())
      count <- messages.modify { m =>
        var totalCleaned = 0
        val updated = m.map { case (roomId, msgs) =>
          val before = msgs.length
          val valid = msgs.filter(_.expiresAt > now)
          totalCleaned += (before - valid.length)
          roomId -> valid
        }
        (updated, totalCleaned)
      }
    } yield count
  }
}

object RoomManager {
  /**
   * Creates a new RoomManager and loads existing rooms from DB.
   *
   * @param repo Room repository for persistence
   * @return Initialized RoomManager with rooms loaded from DB
   */
  def create(repo: RoomRepository): IO[RoomManager] =
    for {
      existingRooms <- repo.loadAll()
      roomMap = existingRooms.map(r => r.id -> r).toMap
      rooms <- Ref.of[IO, Map[String, Room]](roomMap)
      messages <- Ref.of[IO, Map[String, Vector[Message]]](
        roomMap.keys.map(_ -> Vector.empty[Message]).toMap
      )
      _ <- IO.println(s"[RoomManager] Loaded ${roomMap.size} rooms from database")
    } yield new RoomManager(rooms, messages, repo)
}
