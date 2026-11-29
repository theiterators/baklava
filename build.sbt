import com.typesafe.tools.mima.core._

ThisBuild / tlBaseVersion          := "2.4"
ThisBuild / tlCiHeaderCheck        := false
ThisBuild / tlUntaggedAreSnapshots := true
ThisBuild / versionScheme          := Some("early-semver")
ThisBuild / organization           := "pl.iterators"
ThisBuild / organizationName       := "Iterators"
ThisBuild / startYear              := Some(2024)
ThisBuild / licenses               := Seq(License.Apache2)
ThisBuild / developers             := List(
  tlGitHubDev("luksow", "Łukasz Sowa")
)

val Scala213 = "2.13.18"
val Scala3   = "3.3.7"
ThisBuild / crossScalaVersions := Seq(Scala213, Scala3)
ThisBuild / scalaVersion       := Scala213
ThisBuild / publishTo          := {
  val centralSnapshots = "https://central.sonatype.com/repository/maven-snapshots/"
  if (isSnapshot.value) Some("central-snapshots" at centralSnapshots)
  else localStaging.value
}
ThisBuild / tlMimaPreviousVersions     := Set("2.4.0")
ThisBuild / githubWorkflowJavaVersions := Seq(JavaSpec.temurin("17"))

// The gold files are checked byte-for-byte by ComprehensiveGoldSpec, but byte-identical output
// can still be uncompilable TypeScript — so CI also compiles the TS-emitting formats' gold
// output with tsc against their declared peer dependencies.
ThisBuild / githubWorkflowAddedJobs += WorkflowJob(
  id = "tsc-gold",
  name = "Compile gold TypeScript output",
  scalas = List.empty,
  javas = List.empty,
  steps = List(
    WorkflowStep.Checkout,
    WorkflowStep.Use(UseRef.Public("actions", "setup-node", "v4"), params = Map("node-version" -> "22")),
    WorkflowStep.Run(
      name = Some("tsc: orpc gold"),
      commands = List(
        "cd openapi/src/test/resources/gold/orpc",
        "npm install --no-save typescript@5.9 \"zod@^4\" \"@orpc/contract@^1.14.6\" \"@orpc/client@^1.14.6\" \"@orpc/openapi-client@^1.14.6\"",
        "npx tsc --noEmit --strict --skipLibCheck --target es2022 --module esnext --moduleResolution bundler $(find src -name '*.ts' | sort)"
      )
    ),
    WorkflowStep.Run(
      name = Some("tsc: tsfetch gold"),
      commands = List(
        "cd openapi/src/test/resources/gold/tsfetch",
        "npm install --no-save typescript@5.9",
        "npx tsc --noEmit --strict --skipLibCheck --target es2022 --module esnext --moduleResolution bundler --lib es2022,dom $(find src -name '*.ts' | sort)"
      )
    ),
    WorkflowStep.Run(
      name = Some("tsc: tsrest gold"),
      commands = List(
        "cd openapi/src/test/resources/gold/tsrest",
        "npm install --no-save typescript@5.9 \"zod@^3.25\" \"@ts-rest/core@^3.52\"",
        "npx tsc --noEmit --strict --skipLibCheck --target es2022 --module esnext --moduleResolution bundler $(find src -name '*.ts' | sort)"
      )
    )
  )
)

scalacOptions += "-Xmax-inlines:64"

lazy val noPublishSettings =
  Seq(
    publishArtifact := false
  )

lazy val perScalaVersionTestSources = Test / unmanagedSourceDirectories ++= {
  val base = baseDirectory.value
  CrossVersion.partialVersion(scalaVersion.value) match {
    case Some((3, _)) => Seq(base / "src" / "test" / "scala-3")
    case Some((2, _)) => Seq(base / "src" / "test" / "scala-2")
    case _            => Seq()
  }
}

lazy val baklava =
  tlCrossRootProject.aggregate(
    core,
    tscommon,
    simple,
    openapi,
    tsrest,
    orpc,
    postman,
    sttpclient,
    tsfetch,
    pekkohttp,
    pekkohttproutes,
    http4s,
    http4sroutes,
    sttp,
    specs2,
    scalatest,
    munit,
    sbtplugin
  )

val swaggerV       = "2.2.45"
val swaggerParserV = "2.1.39"
val pekkoHttpV     = "1.3.0"
val pekkoV         = "1.1.5"
val kebsV          = "2.1.4"
val circeV         = "0.14.15"
val jsoniterV      = "2.13.39"
val specs2V        = "4.23.0"
val scalatestV     = "3.2.19"
val munitV         = "1.2.4"
val http4sV        = "0.23.33"
val reflectionsV   = "0.10.2"
val hearthV        = "0.4.3"

val enumeratumV     = "1.9.6"
val pekkoHttpJsonV  = "3.9.0"
val testcontainersV = "0.44.1"

val webjarsLocatorV = "0.52"
val swaggerUiV      = "5.32.1"
val typesafeConfigV = "1.4.6"
val sttpModelV      = "1.7.17"
val sttpClient4V    = "4.0.25"

lazy val core = project
  .in(file("core"))
  .settings(
    name := "baklava-core",
    perScalaVersionTestSources,
    mimaBinaryIssueFilters ++= Seq(
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.BaklavaSchemaSerializable.apply"),
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.BaklavaSchemaSerializable.copy"),
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.BaklavaSchemaSerializable.this")
    ),
    // Hearth's cross-quotes expand to code carrying @nowarn, which 2.13 flags when there is nothing to suppress
    scalacOptions ++= (if (scalaVersion.value.startsWith("2.")) Seq("-Wconf:msg=@nowarn annotation does not suppress:s") else Nil),
    libraryDependencies ++=
      Seq(
        "org.reflections"                        % "reflections"           % reflectionsV,
        "io.circe"                              %% "circe-parser"          % circeV,
        "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-core"   % jsoniterV,
        "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-macros" % jsoniterV  % "provided",
        "com.softwaremill.sttp.model"           %% "core"                  % sttpModelV,
        "org.scalatest"                         %% "scalatest"             % scalatestV % "test",
        // Schema derivation macros (cross-compiled with Hearth's cross-quotes)
        "com.kubuszok" %% "hearth" % hearthV
      ) ++ (
        if (scalaVersion.value.startsWith("3")) {
          Seq(
            compilerPlugin("com.kubuszok" % "hearth-cross-quotes_3" % hearthV),
            "pl.iterators" %% "kebs-opaque"  % kebsV % "test",
            "pl.iterators" %% "kebs-baklava" % kebsV % "test"
          )
        } else
          Seq(
            "org.scala-lang" % "scala-compiler" % scalaVersion.value % "provided",
            "org.scala-lang" % "scala-reflect"  % scalaVersion.value
          )
      )
  )

lazy val simple = project
  .in(file("simple"))
  .dependsOn(core, scalatest % "test")
  .settings(
    name := "baklava-simple"
  )

lazy val postman = project
  .in(file("postman"))
  .dependsOn(core, scalatest % "test")
  .settings(
    name := "baklava-postman",
    libraryDependencies ++= Seq(
      "io.circe" %% "circe-core"   % circeV,
      "io.circe" %% "circe-parser" % circeV
    )
  )

lazy val tscommon = project
  .in(file("tscommon"))
  .dependsOn(core)
  .settings(
    name := "baklava-tscommon",
    mimaBinaryIssueFilters ++= Seq(
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.tscommon.TsSchemaRefs.schemasFileContent"),
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.tscommon.TsZodDialect.apply"),
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.tscommon.TsZodDialect.copy"),
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.tscommon.TsZodDialect.this"),
      ProblemFilters.exclude[DirectMissingMethodProblem]("pl.iterators.baklava.tscommon.TsZodRenderer.this")
    )
  )

lazy val tsrest = project
  .in(file("tsrest"))
  .dependsOn(core, tscommon, scalatest % "test")
  .settings(
    name := "baklava-tsrest"
  )

lazy val orpc = project
  .in(file("orpc"))
  .dependsOn(core, tscommon, scalatest % "test")
  .settings(
    name := "baklava-orpc"
  )

lazy val sttpclient = project
  .in(file("sttpclient"))
  .dependsOn(core, scalatest % "test")
  .settings(
    name := "baklava-sttpclient"
  )

lazy val tsfetch = project
  .in(file("tsfetch"))
  .dependsOn(core, tscommon, scalatest % "test")
  .settings(
    name := "baklava-tsfetch"
  )

lazy val openapi = project
  .in(file("openapi"))
  .dependsOn(
    core,
    pekkohttp  % "test",
    http4s     % "test",
    scalatest  % "test",
    simple     % "test",
    tsrest     % "test",
    orpc       % "test",
    postman    % "test",
    sttpclient % "test",
    sttp       % "test",
    tsfetch    % "test"
  )
  .settings(
    name := "baklava-openapi",
    // Formatters write to fixed target/baklava/<format> paths; suites that invoke them
    // (ComprehensiveGoldSpec, BaklavaDslFormatterOpenAPIConfigSpec) corrupt each other's
    // output when run in parallel threads.
    Test / parallelExecution := false,
    scalacOptions ++= {
      CrossVersion.partialVersion(scalaVersion.value) match {
        case Some((3, _)) => Seq("-Xmax-inlines:64")
        case _            => Nil
      }
    },
    libraryDependencies ++= Seq(
      "io.swagger.core.v3"    % "swagger-core"                   % swaggerV,
      "io.swagger.parser.v3"  % "swagger-parser"                 % swaggerParserV,
      "com.beachape"         %% "enumeratum"                     % enumeratumV     % "test",
      "pl.iterators"         %% "kebs-enumeratum"                % kebsV           % "test",
      "pl.iterators"         %% "kebs-circe"                     % kebsV           % "test",
      "com.github.pjfanning" %% "pekko-http-circe"               % pekkoHttpJsonV  % "test",
      "org.http4s"           %% "http4s-ember-client"            % http4sV         % "test",
      "org.http4s"           %% "http4s-circe"                   % http4sV         % "test",
      "com.dimafeng"         %% "testcontainers-scala-scalatest" % testcontainersV % "test"
    )
  )

lazy val pekkohttp = project
  .in(file("pekkohttp"))
  .dependsOn(core)
  .settings(
    name := "baklava-pekko-http",
    libraryDependencies ++= Seq(
      "org.apache.pekko" %% "pekko-http"         % pekkoHttpV,
      "org.apache.pekko" %% "pekko-http-testkit" % pekkoHttpV,
      "org.apache.pekko" %% "pekko-stream"       % pekkoV
    )
  )

lazy val pekkohttproutes = project
  .in(file("pekkohttproutes"))
  .settings(
    name := "baklava-pekko-http-routes",
    libraryDependencies ++= {
      Seq(
        "org.apache.pekko"    %% "pekko-stream"       % pekkoHttpV,
        "org.apache.pekko"    %% "pekko-http"         % pekkoHttpV,
        "com.typesafe"         % "config"             % typesafeConfigV,
        "org.webjars"          % "webjars-locator"    % webjarsLocatorV,
        "io.swagger.core.v3"   % "swagger-core"       % swaggerV,
        "io.swagger.parser.v3" % "swagger-parser"     % swaggerParserV,
        "org.webjars"          % "swagger-ui"         % swaggerUiV,
        "org.apache.pekko"    %% "pekko-http-testkit" % pekkoHttpV % "test",
        "org.apache.pekko"    %% "pekko-testkit"      % pekkoHttpV % "test",
        "org.scalatest"       %% "scalatest"          % scalatestV % "test"
      )
    }
  )

lazy val http4s = project
  .in(file("http4s"))
  .dependsOn(core)
  .settings(
    name := "baklava-http4s",
    libraryDependencies ++= Seq(
      "org.http4s" %% "http4s-dsl" % http4sV
    )
  )

lazy val http4sroutes = project
  .in(file("http4sroutes"))
  .settings(
    name := "baklava-http4s-routes",
    libraryDependencies ++= Seq(
      "org.http4s"          %% "http4s-dsl"      % http4sV,
      "org.http4s"          %% "http4s-server"   % http4sV,
      "org.webjars"          % "webjars-locator" % webjarsLocatorV,
      "io.swagger.core.v3"   % "swagger-core"    % swaggerV,
      "io.swagger.parser.v3" % "swagger-parser"  % swaggerParserV,
      "org.webjars"          % "swagger-ui"      % swaggerUiV,
      "org.scalatest"       %% "scalatest"       % scalatestV % "test"
    )
  )

lazy val sttp = project
  .in(file("sttp"))
  .dependsOn(core, scalatest % "test")
  .settings(
    name := "baklava-sttp",
    libraryDependencies ++= Seq(
      "com.softwaremill.sttp.client4" %% "core" % sttpClient4V
    )
  )

lazy val specs2 = project
  .in(file("specs2"))
  .dependsOn(core)
  .settings(
    name := "baklava-specs2",
    libraryDependencies ++= Seq(
      "org.specs2" %% "specs2-core" % specs2V
    )
  )

lazy val scalatest = project
  .in(file("scalatest"))
  .dependsOn(core)
  .settings(
    name := "baklava-scalatest",
    libraryDependencies ++= Seq(
      "org.scalatest" %% "scalatest" % scalatestV
    )
  )

lazy val munit = project
  .in(file("munit"))
  .dependsOn(core)
  .settings(
    name := "baklava-munit",
    libraryDependencies ++= Seq(
      "org.scalameta" %% "munit" % munitV
    )
  )

lazy val sbtplugin = project
  .in(file("sbtplugin"))
  .enablePlugins(SbtPlugin)
  .settings(
    name               := "baklava-sbt-plugin",
    scalaVersion       := "2.12.21",
    crossScalaVersions := Seq("2.12.21", "3.8.4"),
    tlJdkRelease       := {
      scalaBinaryVersion.value match {
        case "2.12" => Some(8)
        case _      => Some(17)
      }
    },
    pluginCrossBuild / sbtVersion := {
      scalaBinaryVersion.value match {
        case "2.12" => "1.3.10" // set minimum sbt version
        case _      => "2.0.0"
      }
    }
  )

lazy val docs = project
  .in(file("baklava-docs"))
  .dependsOn(core % "test->test;compile->compile")
  .enablePlugins(MdocPlugin, DocusaurusPlugin)
  .settings(noPublishSettings *)
  .settings(
    name        := "docs",
    description := "Baklava documentation",
    moduleName  := "baklava-docs"
  )
  .settings(
    mdocVariables := Map(
      "VERSION" -> version.value
    )
  )

Test / scalafmtOnCompile      := true
ThisBuild / scalafmtOnCompile := true
