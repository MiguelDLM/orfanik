# Orfanik Store

Catálogo remoto de animaciones GIF para **Orfanik** (`https://github.com/MiguelDLM/orfanik`).
La app sincroniza `store/catalog.json` desde `main` usando `ETag` (`304 Not Modified`) y cachea los GIFs de forma incremental por versión `"v"`, por lo que cualquier animación añadida aquí aparece en la pestaña **En línea** sin actualizar el APK.

## Cómo añadir una animación nueva

1. Coloca tu archivo `.gif` en `store/gifs/` (tamaño recomendado: `32x16`, `32x32` o `64x64`, codificado con Global Color Table única `lct=0` y `< 4 KB` para máxima compatibilidad con AC635N).
2. Añade una entrada al arreglo `items` en `store/catalog.json`:

```json
{
  "id": "mi_animacion",
  "title": "Mi Animación",
  "category": "Neón",
  "width": 32,
  "height": 16,
  "badge": "✨",
  "path": "gifs/mi_animacion.gif",
  "author": "MiguelDLM",
  "v": 1
}
```

3. Haz `git commit` y `git push` a `main`.
