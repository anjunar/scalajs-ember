package ember.editor.ui

import ember.editor.core.*
import ember.editor.html.*
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.html.TextComponent
import com.anjunar.scalaee.ui.browser.{DomNodes, HostElement}
import com.anjunar.scalaee.ui.component.HostNode
import com.anjunar.scalaee.ui.html.ElementComponent

/** Eine UI-Komponente mit semantischem Tag und Attributen.
  *
  * Der gemeinsame Nenner fuer alle Dokumentknoten. Ein Adapter braucht dafuer keine eigene Klasse
  * -- und bekommt damit auch keine unbeschraenkten DOM-Schreibrechte (§15.1): er beschreibt Tag und
  * Attribute, das Schreiben besorgt diese Komponente.
  */
abstract class SemanticElement(val tagName: String) extends ElementComponent:

  private var applied = Vector.empty[HtmlAttribute]

  private var presented = Vector.empty[CssDeclaration]

  override def compose(): Unit =
    write(applied)
    if presented.isEmpty then baseOnly() else withBase()
    present(presented)

  /** Declarations the element has whatever its presentation: an editable text block keeps its white
    * space. Name and value, as `setStyle` takes them.
    */
  protected def baseStyle: Vector[(String, String)] = Vector.empty

  // Without a presentation the base is the style attribute, written as it reads, so that the
  // browser's DOM and the server's HTML are the same string. With one, the base goes through
  // `setStyle` like the presentation: on the server the attribute and the declarations would
  // be two `style` attributes, in the browser the attribute would replace the declarations.
  private def baseOnly(): Unit =
    if baseStyle.nonEmpty then
      host.setAttribute("style", baseStyle.map((name, value) => s"$name: $value").mkString("; "))

  private def withBase(): Unit =
    baseStyle.foreach((name, value) => host.setStyle(name, value))

  /** Fuehrt die Attribute nach. Unveraenderte werden nicht erneut geschrieben. */
  def setAttributes(next: Vector[HtmlAttribute]): Unit =
    if next != applied then
      val previous = applied
      applied = next
      if isBound then
        // Entfallene zuerst, sonst bliebe ein Attribut stehen, das der neue Stand nicht kennt.
        previous
          .filterNot(attribute => next.exists(_.name == attribute.name))
          .foreach(attribute => host.removeAttribute(attribute.name))
        write(next.filterNot(previous.contains))

  private def write(attributes: Vector[HtmlAttribute]): Unit =
    attributes.foreach(attribute => host.setAttribute(attribute.name, attribute.value))

  /** Brings the node's presentation up to date (C-WL9): through `setStyle`, one declaration at a
    * time, so that the closed attribute list never has to let `style` through. Unchanged
    * declarations are not written again.
    */
  def setPresentation(next: Vector[CssDeclaration]): Unit =
    if next != presented then
      val previous = presented
      presented = next
      if isBound then
        if previous.isEmpty && baseStyle.nonEmpty then
          host.removeAttribute("style")
          withBase()
        previous
          .filterNot(declaration => next.exists(_.property eq declaration.property))
          .foreach(declaration => host.removeStyle(declaration.property.name))
        present(next.filterNot(previous.contains))

  private def present(declarations: Vector[CssDeclaration]): Unit =
    declarations.foreach(declaration => host.setStyle(declaration.property.name, declaration.value))
