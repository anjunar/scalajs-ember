package ember.editor.core

/** The identifier of a kind of block formatting, as a [[MarkId]] is of a kind of mark: a versioned
  * wire name such as `ember.format.alignment/1` (docs/WORD-LEVEL-PLAN.md, 5.3.2).
  */
opaque type PropertyId = String

object PropertyId:

  /** The id with this name; throws [[EditorContractViolation]] for an empty name or one with
    * whitespace or control characters.
    */
  def apply(value: String): PropertyId =
    parse(value).getOrElse(throw EditorContractViolation(s"Not a property id: `$value`"))

  /** The id with this name, or `None` for an empty name or one with whitespace or control
    * characters.
    */
  def parse(value: String): Option[PropertyId] =
    if value.nonEmpty && !value.exists(c => c.isWhitespace || c.isControl) then Some(value)
    else None

  given Ordering[PropertyId] = Ordering.String

  extension (id: PropertyId) def value: String = id
