package com.rxxuzi.charon.storage

import cats.effect.IO
import cats.implicits.*
import doobie.*
import doobie.implicits.*
import com.rxxuzi.charon.chat.Room

/**
 * Repository for room persistence in SQLite.
 *
 * Only stores room metadata, not messages (which remain in-memory).
 */
class RoomRepository(db: Database) {

  private def xa: Transactor[IO] = db.transactor

  /** Saves a new room to the database. */
  def save(room: Room, ownerId: String): IO[Unit] = {
    sql"""
      INSERT OR REPLACE INTO rooms (id, name, owner_id, created_at, expires_at, max_participants, max_messages, is_public, invite_token)
      VALUES (${room.id}, ${room.name}, $ownerId, ${room.createdAt}, ${room.expiresAt}, ${room.maxParticipants}, ${room.maxMessages}, ${if (room.isPublic) 1 else 0}, ${room.inviteToken})
    """.update.run.transact(xa).void
  }

  /** Loads all non-expired rooms from the database. */
  def loadAll(): IO[List[Room]] = {
    val now = System.currentTimeMillis()
    sql"""
      SELECT id, name, created_at, expires_at, max_participants, max_messages, is_public, invite_token
      FROM rooms
      WHERE expires_at > $now
    """.query[(String, Option[String], Long, Long, Int, Int, Int, Option[String])]
      .map { case (id, name, createdAt, expiresAt, maxPart, maxMsg, isPublicInt, inviteToken) =>
        Room(id, name, createdAt, expiresAt, maxPart, maxMsg, isPublicInt == 1, inviteToken)
      }
      .to[List]
      .transact(xa)
  }

  /** Finds a room by ID. */
  def findById(roomId: String): IO[Option[Room]] = {
    sql"""
      SELECT id, name, created_at, expires_at, max_participants, max_messages, is_public, invite_token
      FROM rooms
      WHERE id = $roomId
    """.query[(String, Option[String], Long, Long, Int, Int, Int, Option[String])]
      .map { case (id, name, createdAt, expiresAt, maxPart, maxMsg, isPublicInt, inviteToken) =>
        Room(id, name, createdAt, expiresAt, maxPart, maxMsg, isPublicInt == 1, inviteToken)
      }
      .option
      .transact(xa)
  }

  /** Deletes a room and its members (cascade). */
  def delete(roomId: String): IO[Unit] = {
    val ops = for {
      _ <- sql"DELETE FROM room_members WHERE room_id = $roomId".update.run
      _ <- sql"DELETE FROM rooms WHERE id = $roomId".update.run
    } yield ()
    ops.transact(xa)
  }

  /** Deletes all expired rooms. */
  def deleteExpired(): IO[Int] = {
    val now = System.currentTimeMillis()
    val ops = for {
      _ <- sql"DELETE FROM room_members WHERE room_id IN (SELECT id FROM rooms WHERE expires_at < $now)".update.run
      deleted <- sql"DELETE FROM rooms WHERE expires_at < $now".update.run
    } yield deleted
    ops.transact(xa)
  }

  /** Adds a member to a room. */
  def addMember(roomId: String, visitorId: String): IO[Unit] = {
    val now = System.currentTimeMillis()
    sql"""
      INSERT OR IGNORE INTO room_members (room_id, visitor_id, joined_at)
      VALUES ($roomId, $visitorId, $now)
    """.update.run.transact(xa).void
  }

  /** Gets all members of a room. */
  def getMembers(roomId: String): IO[Set[String]] = {
    sql"SELECT visitor_id FROM room_members WHERE room_id = $roomId"
      .query[String]
      .to[Set]
      .transact(xa)
  }

  /** Gets rooms a visitor has joined. */
  def getRoomsForVisitor(visitorId: String): IO[List[Room]] = {
    val now = System.currentTimeMillis()
    sql"""
      SELECT r.id, r.name, r.created_at, r.expires_at, r.max_participants, r.max_messages, r.is_public, r.invite_token
      FROM rooms r
      INNER JOIN room_members m ON r.id = m.room_id
      WHERE m.visitor_id = $visitorId AND r.expires_at > $now
      ORDER BY m.joined_at DESC
    """.query[(String, Option[String], Long, Long, Int, Int, Int, Option[String])]
      .map { case (id, name, createdAt, expiresAt, maxPart, maxMsg, isPublicInt, inviteToken) =>
        Room(id, name, createdAt, expiresAt, maxPart, maxMsg, isPublicInt == 1, inviteToken)
      }
      .to[List]
      .transact(xa)
  }
}
