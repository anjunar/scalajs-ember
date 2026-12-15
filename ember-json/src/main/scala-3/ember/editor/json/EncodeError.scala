package ember.editor.json

import ember.editor.core.*

/** Ein Fehlschlag beim Kodieren. */
sealed trait EncodeError extends EditorError

object EncodeError:

  final case class NoCodec(nodeId: NodeId, nodeClass: String, override val path: DiagnosticPath)
      extends EncodeError:
    def message: String =
      s"Fuer `${nodeId.value}` ($nodeClass) ist kein NodeJsonCodec registriert."

  final case class NoMarkCodec(nodeId: NodeId, markId: MarkId, override val path: DiagnosticPath)
      extends EncodeError:
    def message: String =
      s"Fuer die Markierung `${markId.value}` an `${nodeId.value}` ist kein MarkJsonCodec " +
        "registriert."

  /** A block property has no [[PropertyJsonCodec]]. */
  final case class NoPropertyCodec(
      nodeId: NodeId,
      propertyId: PropertyId,
      override val path: DiagnosticPath
  ) extends EncodeError:
    def message: String =
      s"No PropertyJsonCodec is registered for the property `${propertyId.value}` of " +
        s"`${nodeId.value}`."

  /** A node's codec wrote no `format`, although the node carries formatting: the formatting would
    * be lost without a word (docs/WORD-LEVEL-PLAN.md, C-WL8).
    */
  final case class FormatNotWritten(nodeId: NodeId, override val path: DiagnosticPath)
      extends EncodeError:
    def message: String =
      s"The codec of `${nodeId.value}` wrote no `format`, but the node carries formatting."

  /** A node's codec wrote no `marks`, although the node carries marks. */
  final case class MarksNotWritten(nodeId: NodeId, override val path: DiagnosticPath)
      extends EncodeError:
    def message: String =
      s"The codec of `${nodeId.value}` wrote no `marks`, but the node carries marks."
