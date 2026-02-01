package com.rxxuzi.charon.chat

import cats.effect.IO
import munit.CatsEffectSuite
import scala.concurrent.duration.*
import com.rxxuzi.charon.TestHelper

class CleanerSpec extends CatsEffectSuite {

  private val testOwnerId = "test-owner-id"

  test("cleanOnce removes expired rooms") {
    for {
      manager <- TestHelper.createTestRoomManager
      _ <- manager.createRoom(name = Some("Short-lived"), isPublic = true, ttl = 1.milli, ownerId = testOwnerId)
      _ <- manager.createRoom(name = Some("Long-lived"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      _ <- IO.sleep(10.millis)
      cleaner = Cleaner(manager)
      cleaned <- cleaner.cleanOnce
      _ = assertEquals(cleaned, 1)
      remaining <- manager.listPublicRooms
      _ = assertEquals(remaining.length, 1)
      _ = assertEquals(remaining.head.name, Some("Long-lived"))
    } yield ()
  }

  test("cleanOnce returns 0 when nothing to clean") {
    for {
      manager <- TestHelper.createTestRoomManager
      _ <- manager.createRoom(name = Some("Valid"), isPublic = true, ttl = 1.hour, ownerId = testOwnerId)
      cleaner = Cleaner(manager)
      cleaned <- cleaner.cleanOnce
      _ = assertEquals(cleaned, 0)
    } yield ()
  }

  test("cleaner handles empty room list") {
    for {
      manager <- TestHelper.createTestRoomManager
      cleaner = Cleaner(manager)
      cleaned <- cleaner.cleanOnce
      _ = assertEquals(cleaned, 0)
    } yield ()
  }
}
