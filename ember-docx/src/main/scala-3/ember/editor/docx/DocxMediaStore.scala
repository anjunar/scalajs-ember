package ember.editor.docx

import ember.editor.image.{MediaId, MediaReference, MediaUrlPolicy}

import scala.concurrent.{ExecutionContext, Future}

/** Where the binary parts of a DOCX file go and come from (docs/WORD-LEVEL-PLAN.md, 5.10): the
  * application's media service. Documents hold no file data; the import hands each picture and each
  * embedded file to the store and keeps the reference it gets, and the export asks the store for
  * the bytes behind a reference.
  *
  * A store decides itself where the bytes live and under which address; the address it returns must
  * pass the profile's media policy, or the document will not decode.
  */
trait DocxMediaStore:

  /** Keeps `bytes` and names them. `name` is the part's name in the package, for a store that wants
    * a file name; `contentType` is the part's content type.
    */
  def store(bytes: Array[Byte], contentType: String, name: String)(using
      ExecutionContext
  ): Future[Either[DocxError, MediaReference]]

  /** The bytes behind a reference this store or another gave, or `None` when it has none. */
  def load(reference: MediaReference)(using ExecutionContext): Future[Option[Array[Byte]]]

object DocxMediaStore:

  /** A store in memory, for tests and for an application that keeps a document's media beside it:
    * every part under `media/<n>.<extension>`, a relative address that the default media policy
    * accepts, and the same number as its media id.
    */
  def inMemory(policy: MediaUrlPolicy = MediaUrlPolicy.default): InMemory = new InMemory(policy)

  final class InMemory private[DocxMediaStore] (policy: MediaUrlPolicy) extends DocxMediaStore:

    private val kept = scala.collection.mutable.LinkedHashMap.empty[String, Array[Byte]]

    /** The bytes kept, by address. */
    def entries: Map[String, Array[Byte]] = kept.toMap

    def store(bytes: Array[Byte], contentType: String, name: String)(using
        ExecutionContext
    ): Future[Either[DocxError, MediaReference]] =
      val dot       = name.lastIndexOf('.')
      val extension =
        if dot >= 0 && dot > name.lastIndexOf('/') then
          Ascii.lower(name.substring(dot + 1)).filter(_.isLetterOrDigit)
        else "bin"
      val number  = kept.size + 1
      val address = s"media/$number.${if extension.isEmpty then "bin" else extension}"
      kept.update(address, bytes.clone())
      Future.successful(
        policy
          .parse(address)
          .left
          .map(_ => DocxError.Unwritable("the media policy refuses the store's addresses"))
          .map(url => MediaReference(url, Some(MediaId(number.toString))))
      )

    def load(reference: MediaReference)(using ExecutionContext): Future[Option[Array[Byte]]] =
      Future.successful(kept.get(reference.src.value).map(_.clone()))
