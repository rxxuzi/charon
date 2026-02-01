ThisBuild / version := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := "3.3.1"
ThisBuild / organization := "com.rxxuzi"

lazy val root = (project in file("."))
  .enablePlugins(SbtTwirl)
  .settings(
    name := "charon",
    version := "0.1.0",
    idePackagePrefix := Some("com.rxxuzi.charon"),

    // Twirl template imports
    TwirlKeys.templateImports ++= Seq(
      "com.rxxuzi.charon.model._",
      "com.rxxuzi.charon.web.ViewHelpers._"
    ),

    libraryDependencies ++= Seq(
      "org.http4s"    %% "http4s-ember-server" % "0.23.24",
      "org.http4s"    %% "http4s-ember-client" % "0.23.24",
      "org.http4s"    %% "http4s-dsl"          % "0.23.24",
      "org.http4s"    %% "http4s-circe"        % "0.23.24",
      "org.typelevel" %% "cats-effect"         % "3.5.2",
      "io.circe"      %% "circe-core"          % "0.14.6",
      "io.circe"      %% "circe-generic"       % "0.14.6",
      "io.circe"      %% "circe-parser"        % "0.14.6",
      "org.xerial"     % "sqlite-jdbc"         % "3.44.1.0",
      "org.tpolecat"  %% "doobie-core"         % "1.0.0-RC4",
      "org.typelevel" %% "log4cats-slf4j"      % "2.6.0",
      "ch.qos.logback" % "logback-classic"     % "1.4.11",

      // Test dependencies
      "org.scalameta" %% "munit"               % "1.0.0"  % Test,
      "org.typelevel" %% "munit-cats-effect"   % "2.0.0"  % Test
    )
  )
