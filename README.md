# Kuro Library (Android Nativo)

Biblioteca personal 100% offline y lector avanzado de manga, cómics, manhwa/webtoons, documentos PDF y libros EPUB, reescrita de forma nativa en **Kotlin**, **Jetpack Compose** y **Material 3**.

## Características principales

- **Importación versátil sin permisos amplios**: Soporte para **CBZ, ZIP, PDF, EPUB, imágenes individuales y carpetas de imágenes** mediante Android Storage Access Framework (SAF) y Photo Picker.
- **Almacenamiento dual**: Elige entre guardar una **Copia Interna** independiente en Kuro Library o mantener una **Referencia** al archivo original en tu dispositivo, con diagnóstico de archivos, re-vinculación y liberación de copias internas.
- **Lector inmersivo de imágenes y PDF**: Modos **Cascada (Webtoon)**, **Manga (RTL)** y **Cómic (LTR)**, doble página, ajuste de escala, brillo, inversión de colores, zoom con pellizco/doble toque, salto directo de página, miniaturas, marcadores y caché LRU optimizada para tomos de más de 500 páginas.
- **Lector EPUB adaptativo**: Renderizado capítulo por capítulo con temas **Sepia / Claro / Oscuro**, tamaño de fuente (`A-`/`A+`), interlineado, fuentes integradas o importación de fuentes personalizadas (`.ttf`/`.otf`), índice de capítulos y pantalla completa.
- **Organización completa**: Series y tomos (con ordenamiento manual, numérico o alfabético), colecciones personalizables por color, historial de lectura con estadísticas y filtros avanzados.
- **Copias de seguridad y personalización visual**: Exportación e importación `.JSON` y `.ZIP` (con archivos físicos incluidos) con vista previa y modos Combinar / Sobrescribir, además de temas AMOLED, Carbón, Claro, Sistema y editor completo de 8 colores con paletas predefinidas.
