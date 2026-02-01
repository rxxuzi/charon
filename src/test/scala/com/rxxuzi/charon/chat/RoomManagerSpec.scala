package com.rxxuzi.charon.chat

import cats.effect.IO
import munit.CatsEffectSuite
import scala.concurrent.duration.*
import com.rxxuzi.charon.TestHelper

class RoomManagerSpec extends CatsEffectSuite {

  private val testOwnerId = "test-owner-id"

  test("create room returns Room with generated id") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(name = Some("Test Room"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      _ = assert(room.id.nonEmpty)
      _ = assertEquals(room.name, Some("Test Room"))
      _ = assert(room.isPublic)
      _ = assert(room.expiresAt > room.createdAt)
    } yield ()
  }

  test("create private room generates invite token") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(name = None, isPublic = false, ttl = 1.hour, ownerId = testOwnerId)
      _ = assert(!room.isPublic)
      _ = assert(room.inviteToken.isDefined)
    } yield ()
  }

  test("get room by id returns existing room") {
    for {
      manager <- TestHelper.createTestRoomManager
      created <- manager.createRoom(name = Some("Find Me"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      found <- manager.getRoom(created.id)
      _ = assert(found.isDefined)
      _ = assertEquals(found.get.name, Some("Find Me"))
    } yield ()
  }

  test("get room returns None for non-existent id") {
    for {
      manager <- TestHelper.createTestRoomManager
      found <- manager.getRoom("non-existent-id")
      _ = assert(found.isEmpty)
    } yield ()
  }

  test("listPublicRooms returns only public rooms") {
    for {
      manager <- TestHelper.createTestRoomManager
      _ <- manager.createRoom(name = Some("Public 1"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      _ <- manager.createRoom(name = Some("Private 1"), isPublic = false, ttl = 1.hour, ownerId = testOwnerId)
      _ <- manager.createRoom(name = Some("Public 2"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      publicRooms <- manager.listPublicRooms
      _ = assertEquals(publicRooms.length, 2)
      _ = assert(publicRooms.forall(_.isPublic))
    } yield ()
  }

  test("joinByInvite returns room for valid token") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(name = Some("Private"), isPublic = false, ttl = 1.hour, ownerId = testOwnerId)
      token = room.inviteToken.get
      found <- manager.joinByInvite(token)
      _ = assert(found.isDefined)
      _ = assertEquals(found.get.id, room.id)
    } yield ()
  }

  test("joinByInvite returns None for invalid token") {
    for {
      manager <- TestHelper.createTestRoomManager
      _ <- manager.createRoom(name = None, isPublic = false, ttl = 1.hour, ownerId = testOwnerId)
      found <- manager.joinByInvite("invalid-token")
      _ = assert(found.isEmpty)
    } yield ()
  }

  test("addMessage stores message in room") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(name = Some("Chat"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      msg <- manager.addMessage(room.id, "Hello!", "sender-token", MessageType.Text)
      _ = assert(msg.isDefined)
      _ = assertEquals(msg.get.content, "Hello!")
      messages <- manager.getMessages(room.id)
      _ = assertEquals(messages.length, 1)
    } yield ()
  }

  test("getMessages returns messages in order") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(name = Some("Chat"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      _ <- manager.addMessage(room.id, "First", "sender1", MessageType.Text)
      _ <- manager.addMessage(room.id, "Second", "sender2", MessageType.Text)
      _ <- manager.addMessage(room.id, "Third", "sender1", MessageType.Text)
      messages <- manager.getMessages(room.id)
      _ = assertEquals(messages.length, 3)
      _ = assertEquals(messages.map(_.content), List("First", "Second", "Third"))
    } yield ()
  }

  test("deleteRoom removes room and its messages") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(name = Some("ToDelete"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      _ <- manager.addMessage(room.id, "Message", "sender", MessageType.Text)
      deleted <- manager.deleteRoom(room.id)
      _ = assert(deleted)
      found <- manager.getRoom(room.id)
      _ = assert(found.isEmpty)
    } yield ()
  }

  test("cleanExpired removes expired rooms") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(name = Some("Expired"), isPublic = true, ttl = 1.milli, ownerId = testOwnerId)
      _ <- IO.sleep(10.millis)
      cleaned <- manager.cleanExpired
      _ = assert(cleaned >= 1)
      found <- manager.getRoom(room.id)
      _ = assert(found.isEmpty)
    } yield ()
  }

  test("room enforces max messages limit") {
    for {
      manager <- TestHelper.createTestRoomManager
      room <- manager.createRoom(
        name = Some("Limited"),
        isPublic = true,
        ttl = 1.hour,
        ownerId = testOwnerId,
        maxMessages = 3
      )
      _ <- manager.addMessage(room.id, "Msg1", "s", MessageType.Text)
      _ <- manager.addMessage(room.id, "Msg2", "s", MessageType.Text)
      _ <- manager.addMessage(room.id, "Msg3", "s", MessageType.Text)
      _ <- manager.addMessage(room.id, "Msg4", "s", MessageType.Text)
      messages <- manager.getMessages(room.id)
      _ = assertEquals(messages.length, 3)
      _ = assertEquals(messages.map(_.content), List("Msg2", "Msg3", "Msg4"))
    } yield ()
  }
}
