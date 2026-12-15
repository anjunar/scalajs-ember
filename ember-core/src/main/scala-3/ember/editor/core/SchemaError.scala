package ember.editor.core

/** Fehler beim Aufbau eines [[Schema]]. Geschlossen wie alle Validierungsergebnisse (§8.1). */
sealed trait SchemaError extends EditorError

object SchemaError:

  /** Zwei Deskriptoren beanspruchen denselben Wire-Namen. */
  final case class DuplicateTypeId(typeId: NodeTypeId) extends SchemaError:
    def message: String =
      s"Die NodeTypeId `${typeId.value}` ist mehrfach registriert."
    override def path: DiagnosticPath = DiagnosticPath.field(typeId.value)

  /** Two mark descriptors describe the same kind of mark. */
  final case class DuplicateMarkId(markId: MarkId) extends SchemaError:
    def message: String = s"The MarkId `${markId.value}` has more than one descriptor."
    override def path: DiagnosticPath = DiagnosticPath.field(markId.value)

  /** Two property descriptors describe the same kind of property. */
  final case class DuplicatePropertyId(propertyId: PropertyId) extends SchemaError:
    def message: String =
      s"The PropertyId `${propertyId.value}` has more than one descriptor."
    override def path: DiagnosticPath = DiagnosticPath.field(propertyId.value)
