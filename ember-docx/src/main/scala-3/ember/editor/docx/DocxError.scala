package ember.editor.docx

/** Why a file was refused, or could not be written (docs/WORD-LEVEL-PLAN.md, 5.10).
  *
  * An error says what kind of thing was wrong and, for XML, where. It never carries text of the
  * file: no name of an entry, no content, no attribute value. What a reader of untrusted files
  * reports must be safe to log and to show. Two kinds are worded for the person who opened the
  * file, because they are what such a person meets: [[Protected]] and [[OpenDocument]] (F-WL4-11).
  */
enum DocxError(val kind: String):

  // The ZIP container.
  case NotAZip extends DocxError("zip: no end-of-central-directory record")

  /** An OLE compound file: what a document with a password is, and a binary document of before 2007
    * under a new name.
    */
  case Protected
      extends DocxError(
        "The file is protected by a password, or it is an old binary Word document."
      )

  case Truncated(what: String)        extends DocxError(s"zip: truncated $what")
  case Zip64                          extends DocxError("zip: Zip64 is not supported")
  case MultiDisk                      extends DocxError("zip: an archive on several disks")
  case Encrypted                      extends DocxError("zip: an encrypted entry")
  case UnsupportedMethod(method: Int) extends DocxError(s"zip: compression method $method")
  case BadSignature(what: String) extends DocxError(s"zip: no $what signature where one must be")
  case BadEntryName(why: String)  extends DocxError(s"zip: an entry name $why")
  case DuplicateEntry             extends DocxError("zip: two entries of one name")
  case SizeMismatch extends DocxError("zip: an entry is not as long as the directory says")
  case ChecksumMismatch
      extends DocxError("zip: an entry does not have the checksum the directory names")
  case InflateFailed extends DocxError("zip: the deflate data is broken")
  case DeflateFailed extends DocxError("zip: the platform could not compress an entry")

  // The limits.
  case ArchiveTooLarge(limit: Long) extends DocxError("limit: the archive is larger than allowed")
  case TooManyEntries(limit: Int)   extends DocxError("limit: more entries than allowed")
  case EntryTooLarge(limit: Long)   extends DocxError("limit: an entry is larger than allowed")
  case TotalTooLarge(limit: Long)
      extends DocxError("limit: the entries together are larger than allowed")
  case RatioTooHigh(limit: Int) extends DocxError("limit: an entry is compressed more than allowed")

  // The package. A bad part name is one that could be taken for a path: it ends the read. An odd
  // one merely is no part name: the item that bears it is no part, and is passed over (F-WL4-9).
  case BadPartName(why: String)  extends DocxError(s"opc: a part name $why")
  case OddPartName(why: String)  extends DocxError(s"opc: a name that is no part name, $why")
  case MissingPart(what: String) extends DocxError(s"opc: no $what")

  /** An OpenDocument package: a ZIP whose first item is `mimetype`. */
  case OpenDocument
      extends DocxError(
        "The file is an OpenDocument file (for example from LibreOffice), not a Word document."
      )

  case BadPackage(why: String) extends DocxError(s"opc: $why")

  // Text and XML. `offset` counts UTF-16 units from the start of the part.
  case NotUtf8                               extends DocxError("text: a part is not UTF-8")
  case Xml(problem: XmlProblem, offset: Int) extends DocxError(s"xml: ${problem.text}")

  // WordprocessingML.
  /** A namespace the document says a reader must understand (`mc:MustUnderstand`) that Ember does
    * not: the import stops, as the markup compatibility rules demand.
    */
  case MustUnderstand
      extends DocxError("wml: the document requires a namespace Ember does not understand")

  case NotAWordDocument(why: String) extends DocxError(s"wml: $why")

  // The export.
  /** The document could not be written as DOCX: a node with no way into WordprocessingML that is
    * not even a preserved fragment, or a preserved fragment that no longer parses.
    */
  case Unwritable(why: String) extends DocxError(s"export: $why")

/** What an XML part can be refused for. A closed list, so that nothing of the part is quoted. */
enum XmlProblem(val text: String):
  case Doctype         extends XmlProblem("a document type declaration")
  case UndefinedEntity extends XmlProblem("a reference to an entity that is not one of the five")
  case BadCharacterReference   extends XmlProblem("a character reference that names no character")
  case IllegalCharacter        extends XmlProblem("a character XML does not allow")
  case Malformed(what: String) extends XmlProblem(s"malformed $what")
  case MismatchedEndTag        extends XmlProblem("an end tag that does not close the open element")
  case DuplicateAttribute      extends XmlProblem("an attribute named twice")
  case UnboundPrefix           extends XmlProblem("a namespace prefix that is not declared")
  case BadNamespace            extends XmlProblem("a namespace declaration XML does not allow")
  case UnsupportedEncoding     extends XmlProblem("an encoding other than UTF-8")
  case UnsupportedVersion      extends XmlProblem("an XML version other than 1.0")
  case ContentOutsideRoot      extends XmlProblem("content outside the one root element")
  case UnexpectedEnd           extends XmlProblem("the end of the part inside markup")
  case TooDeep(limit: Int)     extends XmlProblem("elements nested deeper than allowed")
  case TooManyAttributes(limit: Int)
      extends XmlProblem("more attributes on an element than allowed")
  case NameTooLong(limit: Int) extends XmlProblem("a name longer than allowed")
