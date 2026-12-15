package ember.editor.json

import ember.editor.core.*

/** Was ein Codec beim Kodieren ueber seine Umgebung wissen darf.
  *
  * Since 3.0 also the property codecs, for a node's `format` ([[FormatJson]]).
  */
final case class EncodeContext(
    nodeId: NodeId,
    path: DiagnosticPath,
    marks: MarkSupport,
    properties: PropertySupport = PropertySupport.empty
)
