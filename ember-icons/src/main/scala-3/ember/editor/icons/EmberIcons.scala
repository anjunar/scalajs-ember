package ember.editor.icons

import ember.editor.toolbar.{IconSet, IconShape}

/** The icons that ship with Ember (docs/RIBBON-PLAN.md, 5.7 and 12.5): a subset of Material
  * Symbols, Outlined, weight 400, each one path in a square view box, for the items of the Word
  * profile and the parts of the ribbon. An application names it in the ribbon's options; one that
  * does not, links none of it.
  *
  * The drawings are Google's, under the Apache License 2.0: see the module's NOTICE.
  */
object EmberIcons extends IconSet:

  // Made once per name: a renderer asks for the same few again and again.
  private val shapes = scala.collection.mutable.HashMap.empty[String, Option[IconShape]]

  def shape(name: String): Option[IconShape] =
    shapes.getOrElseUpdate(
      name,
      EmberIconPaths.paths
        .get(name)
        .map(new IconShape(_, EmberIconPaths.MinX, EmberIconPaths.MinY, EmberIconPaths.Size))
    )

  /** The names of the set, in order. */
  def names: Vector[String] = EmberIconPaths.paths.keys.toVector.sorted
