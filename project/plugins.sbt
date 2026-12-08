addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.23.0")
// Signs the Maven Central bundle (`publishSigned`, scripts/publish-central.*). Same version as
// scalajs-ui, which publishes through the same sbt 2 staging path.
addSbtPlugin("com.github.sbt" % "sbt-pgp"      % "2.3.2")
addSbtPlugin("org.scalameta"  % "sbt-scalafmt" % "2.6.1")
// Scala EE UI's port (UI8): the rule set that moves scalajs-ui 1.1.x code to Scala EE UI runs through Scalafix.
addSbtPlugin("ch.epfl.scala"  % "sbt-scalafix" % "0.14.9")
// Scala EE UI's port (UI8): a form over a model binds through the model's description. The editor's suites mark their
// model @reflect; read only from ~/.ivy2/local, as Scala EE UI reads it.
addSbtPlugin("com.anjunar" % "sbt-scala-ee-reflection" % "1.0.1")
