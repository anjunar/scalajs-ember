package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.Runtime
import ember.editor.core.*
import ember.editor.image.ImageNode
import ember.editor.link.LinkNode
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The link and image dialogs on JavaFX, over the browser's dialog service. */
final class FxDialogHostSpec extends AnyFunSuite:

  private final class Dialogs(f: FxToolbarFixture):
    val host               = f.fx(new FxDialogHost(f.service, f.box, () => f.focusEditor()))
    val link               = new FxLinkDialog(f.service, host)
    val image              = new FxImageDialog(f.service, host)
    def open: FxOpenDialog =
      f.fx(host.current.getOrElse(throw new AssertionError("no dialog is open")))

  private def links(f: FxToolbarFixture): Vector[LinkNode] =
    f.fx(f.session.document.inDocumentOrder.collect { case link: LinkNode => link }.toVector)

  private def images(f: FxToolbarFixture): Vector[ImageNode] =
    f.fx(f.session.document.inDocumentOrder.collect { case image: ImageNode => image }.toVector)

  test("the link dialog makes the selection a link and gives the focus back to the editor") {
    val f = new FxToolbarFixture
    try
      val d = new Dialogs(f)
      f.select(0, 5)
      assert(f.fx(d.link.open()) == Right(()))
      assert(f.fx(d.host.isOpen) == true)
      val dialog = d.open
      assert(dialog.windowTitle == "Link bearbeiten")
      assert(f.fx(dialog.fields.map(_.getText)) == Vector("", ""))
      assert(f.fx(dialog.fields.map(_.getAccessibleText)) == Vector("Adresse", "Titel"))
      assert(f.fx(dialog.native.isShowing) == true)
      f.fx {
        dialog.fields(0).setText("https://example.com/")
        dialog.fields(1).setText("Example")
        dialog.applyNow()
      }
      assert(f.fx(d.host.isOpen) == false)
      assert(f.fx(dialog.native.isShowing) == false)
      val made = links(f)
      assert(made.map(_.target.url.value) == Vector("https://example.com/"))
      assert(made.map(_.target.title) == Vector(Some("Example")))
      assert(f.text == "Hello world")
      assert(f.focusOwner eq f.editor)
    finally f.dispose()
  }

  test("a link there shows its values and can be removed") {
    val f = new FxToolbarFixture
    try
      val d = new Dialogs(f)
      f.select(0, 5)
      f.fx(d.link.open())
      f.fx {
        d.open.fields(0).setText("https://example.com/")
        d.open.applyNow()
      }
      val inside = f.fx {
        val link = f.session.document.inDocumentOrder.collect { case link: LinkNode => link }.next()
        val text = f.session.document.childrenOf(link.id).head
        RangeSelection.caret(Point.textBefore(text, 2))
      }
      f.fx(f.session.update(_.select(inside): Unit))
      assert(f.fx(d.link.open()) == Right(()))
      assert(f.fx(d.open.fields.map(_.getText)) == Vector("https://example.com/", ""))
      f.fx(d.open.extraNow())
      assert(f.fx(d.host.isOpen) == false)
      assert(links(f).isEmpty)
      assert(f.text == "Hello world")
    finally f.dispose()
  }

  test("a failed apply keeps the dialog open with the reason; Cancel closes it without a change") {
    val f = new FxToolbarFixture
    try
      val d = new Dialogs(f)
      f.select(0, 5)
      f.fx(d.link.open())
      f.fx {
        d.open.fields(0).setText("javascript:alert(1)")
        d.open.applyNow()
      }
      assert(f.fx(d.host.isOpen) == true)
      assert(f.fx(d.open.error).nonEmpty)
      assert(f.fx(d.open.native.isShowing) == true)
      val dialog = d.open
      f.fx(dialog.cancelNow())
      assert(f.fx(d.host.isOpen) == false)
      assert(f.fx(dialog.native.isShowing) == false)
      assert(links(f).isEmpty)
      assert(f.focusOwner eq f.editor)
    finally f.dispose()
  }

  test("the image dialog inserts an image at the caret and edits the selected one") {
    val f = new FxToolbarFixture
    try
      val d = new Dialogs(f)
      f.select(5, 5)
      assert(f.fx(d.image.open()) == Right(()))
      assert(d.open.windowTitle == "Bild einfügen")
      f.fx {
        d.open.fields(0).setText("https://example.com/a.png")
        d.open.fields(1).setText("A picture")
        d.open.applyNow()
      }
      assert(f.fx(d.host.isOpen) == false)
      assert(
        images(f).map(i => i.src.value -> i.alt) == Vector(
          "https://example.com/a.png" -> "A picture"
        )
      )
      f.fx(f.session.update(_.select(NodeSelection(Set(images(f).head.id))): Unit))
      assert(f.fx(d.image.open()) == Right(()))
      assert(d.open.windowTitle == "Bild bearbeiten")
      assert(f.fx(d.open.fields.map(_.getText)) == Vector("https://example.com/a.png", "A picture"))
      f.fx {
        d.open.fields(1).setText("Another")
        d.open.applyNow()
      }
      assert(images(f).map(_.alt) == Vector("Another"))
    finally f.dispose()
  }

  test("one dialog at a time, none in a read-only editor, and unmounting the owner closes it") {
    val f = new FxToolbarFixture
    try
      val d = new Dialogs(f)
      f.select(0, 5)
      assert(f.fx(d.link.open()) == Right(()))
      assert(f.fx(d.image.open()).isLeft)
      val dialog = d.open
      f.fx(d.host.close())
      assert(f.fx(d.host.isOpen) == false)
      f.editable = false
      assert(f.fx(d.link.open()).isLeft)
      assert(f.fx(d.host.isOpen) == false)
      f.editable = true
      assert(f.fx(d.link.open()) == Right(()))
      val second = d.open
      f.fx(Runtime.unmount(f.root))
      assert(f.fx(second.native.isShowing) == false)
      assert(f.fx(d.host.isOpen) == false)
      assert(f.fx(dialog.native.isShowing) == false)
    finally f.dispose()
  }
