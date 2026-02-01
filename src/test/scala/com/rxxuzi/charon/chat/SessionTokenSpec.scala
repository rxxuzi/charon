package com.rxxuzi.charon.chat

import cats.effect.IO
import munit.CatsEffectSuite

class SessionTokenSpec extends CatsEffectSuite {

  test("generate creates non-empty token") {
    for {
      token <- SessionToken.generate("destination123", "room456")
      _ = assert(token.nonEmpty)
    } yield ()
  }

  test("generate creates token of consistent length") {
    for {
      token1 <- SessionToken.generate("dest1", "room1")
      token2 <- SessionToken.generate("dest2", "room2")
      _ = assertEquals(token1.length, token2.length)
      _ = assert(token1.length >= 12) // Base64 of 12 bytes = 16 chars
    } yield ()
  }

  test("same inputs produce different tokens (randomness)") {
    for {
      token1 <- SessionToken.generate("same-dest", "same-room")
      token2 <- SessionToken.generate("same-dest", "same-room")
      _ = assertNotEquals(token1, token2) // Should differ due to timestamp/salt
    } yield ()
  }

  test("different rooms produce different tokens") {
    for {
      token1 <- SessionToken.generate("user1", "room-a")
      token2 <- SessionToken.generate("user1", "room-b")
      _ = assertNotEquals(token1, token2)
    } yield ()
  }

  test("tokens are URL-safe") {
    for {
      token <- SessionToken.generate("dest", "room")
      _ = assert(!token.contains('+'))
      _ = assert(!token.contains('/'))
      _ = assert(!token.contains('='))
    } yield ()
  }
}
