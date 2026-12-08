package ember.editor.control

import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.reflection.annotation.reflect

// A form over a model binds through the model's description: Reflection's plug-in describes the classes marked so.
@reflect
final class ArticleBody(var body: Property[String] = Property(""))
