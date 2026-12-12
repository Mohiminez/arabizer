package app.arabizer;

import java.util.List;

/** مترجم إلى العربية. العنصر null بالنتيجة يعني فشل ذلك النص. */
interface Engine extends AutoCloseable {
    List<String> translate(List<String> texts) throws Exception;

    /** false = ترجمة احتياطية لا تنحفظ، حتى تنعاد بالمحرك الأقوى لاحقاً. */
    default boolean keep(String source) { return true; }

    @Override
    default void close() {}
}
