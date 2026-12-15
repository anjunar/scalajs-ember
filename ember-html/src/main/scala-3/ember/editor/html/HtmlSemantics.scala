package ember.editor.html

import ember.editor.core.*

/** Wie eine Knotenart als HTML aussieht.
  *
  * ==Warum ein gemeinsamer Vertrag==
  *
  * §15.1: "Ein gemeinsamer semantischer Vertrag liefert sowohl eigenstaendige HTML-Ausgabe als auch
  * die Dokumentansicht." Zwei getrennte Beschreibungen -- eine fuer SSR, eine fuer den Browser --
  * wuerden auseinanderlaufen, und der Unterschied faellt erst bei der Hydration auf, also am
  * spaetestmoeglichen Zeitpunkt. Hier gibt es nur eine.
  *
  * Spiegelt bewusst [[NodeType]]: `nodeType` ist der Typzeuge, und alles Verhalten haengt am
  * Deskriptor statt an der Knotenklasse.
  *
  * @tparam N
  *   die Knotenart
  */
trait HtmlSemantics[N <: EditorNode]:

  def nodeType: NodeType[N]

  def shapeOf(node: N, profile: RenderProfile): HtmlShape

  /** The shape of a node in its document (docs/WORD-LEVEL-PLAN.md, 5.3.6).
    *
    * A node of the content profile looks the same wherever it stands, and [[shapeOf]] says how. A
    * formatted node does not: its look is resolved from the styles in the document's head and from
    * the block it stands in, so its semantics override this to read them. Whoever has the document
    * -- the editor's projection, the HTML export, the clipboard -- asks this one.
    */
  def shapeIn(node: N, document: DocumentRead, profile: RenderProfile): HtmlShape =
    shapeOf(node, profile)
