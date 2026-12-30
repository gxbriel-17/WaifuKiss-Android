# Gallery image pipeline

Generate the local, ignored thumbnails from the selected edition assets before a release build.

```powershell
python tools/generate_gallery_blur.py --assets editions/hentai-clicker-desu/assets
# Or run the generation as part of asset preparation
gradle assembleRelease -PgenerateGalleryBlur=true
```

Pillow with WebP support is required for generation. The generator respects EXIF orientation, keeps the aspect ratio and writes blurred thumbnails under `assets/gallery_blur`. It skips files at least as recent as their sources. Delete the generated directory locally to regenerate after changing the algorithm. Normal builds reuse existing thumbnails and package only catalog-selected derivatives. Missing thumbnails display a locked placeholder.

The gallery uses the shared Coil loader with a two-decode BitmapFactory limit. Prefetch runs after 140 ms of idle time for at most the next row and is disposed when scrolling resumes. Preview and gameplay continue to use original artwork.

The existing Issue #44 trace identifies layout stalls and RenderThread waits. Removing live gallery blur reduces a plausible source of extra layers. The trace does not establish GPU saturation or attribute all layout time to Gallery. No new trace or benchmark was run.
