# Créditos y alcance del port
- Cristal: proyecto original, según atribución facilitada por el usuario.
- GABO TV / Roku: aplicación de referencia del port Android (GABOTV_R2).
- Compresso TV: adaptación Android y componentes propios.
La atribución no sustituye la licencia o permiso de redistribución. Conservar el ZIP original sin modificaciones y sin publicar credenciales, recursos ni código de terceros cuya autorización no esté documentada. La beta actual no es una migración íntegra del core.
## Mapa de paridad pendiente
- source/*.brs y MainScene: inicialización, registro, sesión y configuración.
- HomeScreen y componentes asociados: navegación, búsqueda, favoritos y categorías.
- VideoPlayer: reproducción, selección de pistas, subtítulos, colas y controles.
- SettingsScreen, SetupScreen, DebugScreen: preferencias, configuración inicial y diagnóstico.
- M3UTask, ProbeTask: importación, parseo y verificación de listas.
- HdCatalogTask, CatalogData, HdData: catálogo, normalización, resolución y caché.
- SrtTask: subtítulos; ManifestProxy: adaptación de manifiestos compatibles y autorizados.
- XuperTask y adaptadores de catálogo externos: interfaces de proveedor; revisar licencia, autorización y contratos antes de activar.
No copiar secretos ni implementar elusión de controles de acceso. No confundir disponibilidad pública con permiso de redistribución.
