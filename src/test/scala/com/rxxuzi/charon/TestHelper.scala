package com.rxxuzi.charon

import cats.effect.IO
import cats.effect.kernel.Ref
import com.rxxuzi.charon.chat.{Room, RoomManager}
import com.rxxuzi.charon.storage.RoomRepository

/**
 * Test helper that creates a mock RoomRepository for unit tests.
 * Uses in-memory storage instead of SQLite.
 */
object TestHelper {

  /**
   * Creates a RoomManager with a mock in-memory repository.
   * No database required.
   */
  def createTestRoomManager: IO[RoomManager] = {
    val mockRepo = new MockRoomRepository
    RoomManager.create(mockRepo)
  }

  /**
   * Mock RoomRepository that stores everything in memory.
   */
  class MockRoomRepository extends RoomRepository(null) {
    private var rooms: Map[String, (Room, String)] = Map.empty
    private var members: Map[String, Set[String]] = Map.empty

    override def save(room: Room, ownerId: String): IO[Unit] = IO {
      rooms = rooms + (room.id -> (room, ownerId))
    }

    override def loadAll(): IO[List[Room]] = IO {
      val now = System.currentTimeMillis()
      rooms.values.map(_._1).filter(_.expiresAt > now).toList
    }

    override def findById(roomId: String): IO[Option[Room]] = IO {
      rooms.get(roomId).map(_._1)
    }

    override def delete(roomId: String): IO[Unit] = IO {
      rooms = rooms - roomId
      members = members - roomId
    }

    override def deleteExpired(): IO[Int] = IO {
      val now = System.currentTimeMillis()
      val expired = rooms.filter { case (_, (room, _)) => room.expiresAt < now }.keys.toList
      rooms = rooms -- expired
      expired.foreach(id => members = members - id)
      expired.length
    }

    override def addMember(roomId: String, visitorId: String): IO[Unit] = IO {
      val current = members.getOrElse(roomId, Set.empty)
      members = members + (roomId -> (current + visitorId))
    }

    override def getMembers(roomId: String): IO[Set[String]] = IO {
      members.getOrElse(roomId, Set.empty)
    }

    override def getRoomsForVisitor(visitorId: String): IO[List[Room]] = IO {
      val now = System.currentTimeMillis()
      val roomIds = members.filter(_._2.contains(visitorId)).keys.toSet
      rooms.values
        .filter { case (room, _) => roomIds.contains(room.id) && room.expiresAt > now }
        .map(_._1)
        .toList
    }
  }
}
