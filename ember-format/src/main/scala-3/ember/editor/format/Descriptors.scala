package ember.editor.format

import ember.editor.core.*

import scala.reflect.TypeTest

/** The descriptor of a block property that is one Scala type: its id from a wire name, its type
  * witness from the type (docs/WORD-LEVEL-PLAN.md, 5.3.2).
  *
  * The companion of each property of this module extends it, so that the companion is the key a
  * [[FormatSet]] is read with: `format.get(Alignment)`.
  */
abstract class FormatPropertyType[P <: FormatProperty](name: String)(using
    test: TypeTest[FormatProperty, P]
) extends PropertyType[P]:

  final val propertyId: PropertyId = PropertyId(name)

  final def project(property: FormatProperty): Option[P] = property match
    case test(value) => Some(value)
    case _           => None

/** The descriptor of a mark with a value: a font, a size, a colour (docs/WORD-LEVEL-PLAN.md,
  * 5.3.1).
  *
  * Such a mark is a format mark, inclusive, overridden by a later level, and never switched off by
  * a [[MarkOff]]: a run says another value instead, and the validator refuses an "off" against it
  * (F-WL5-12).
  */
abstract class ValueMarkType[M <: TextMark](name: String)(using test: TypeTest[TextMark, M])
    extends MarkType[M]:

  final val markId: MarkId = MarkId(name)

  final def project(mark: TextMark): Option[M] = mark match
    case test(value) => Some(value)
    case _           => None

  override def valued: Boolean = true

/** The descriptor of a mark without a value that is one object, as bold is. */
final class PresenceMarkType(
    mark: TextMark,
    override val resolution: MarkResolution,
    override val kind: MarkKind = MarkKind.Format
) extends MarkType[TextMark]:

  val markId: MarkId = mark.markId

  def project(value: TextMark): Option[TextMark] = if value == mark then Some(mark) else None
