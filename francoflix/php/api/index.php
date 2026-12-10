<?php
/**
 * FrancoFlix — API para hosting común (Apache/Nginx + PHP 7.4 o superior).
 * Misma API que server/index.js. Se llama como:  api/index.php?r=/ruta
 * Los datos se guardan en api/data/db.php (protegido: no se puede leer desde el navegador).
 */
declare(strict_types=1);
error_reporting(E_ALL);
ini_set('display_errors', '0');

// Por si el hosting no tiene la extensión mbstring.
if (!function_exists('mb_substr')) { function mb_substr($s, $start, $len = null) { return $len === null ? substr($s, $start) : substr($s, $start, $len); } }
if (!function_exists('mb_strtolower')) { function mb_strtolower($s) { return strtolower($s); } }

const SESSION_DAYS = 90;
const MAX_ITEMS = 60000;
const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
define('DATA_DIR', __DIR__ . '/data');
define('DB_FILE', DATA_DIR . '/db.php');
const DB_GUARD = "<?php http_response_code(404); exit; ?>\n";

header('Content-Type: application/json; charset=utf-8');
header('Access-Control-Allow-Origin: *');
header('Access-Control-Allow-Headers: Authorization, Content-Type, X-FF-Token, X-FF-Method');
header('Access-Control-Allow-Methods: GET, POST, PATCH, DELETE, OPTIONS');
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
if ($_SERVER['REQUEST_METHOD'] === 'OPTIONS') { http_response_code(204); exit; }

set_exception_handler(function ($e) {
    if ($e instanceof HttpError) { send($e->status, ['error' => $e->getMessage()]); }
    error_log('FrancoFlix: ' . $e);
    send(500, ['error' => 'Error interno del servidor.']);
});

class HttpError extends Exception {
    public $status;
    public function __construct(int $status, string $msg) { parent::__construct($msg); $this->status = $status; }
}
function fail(int $status, string $msg) { throw new HttpError($status, $msg); }
function send(int $status, $data) {
    http_response_code($status);
    echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}
function now_ms(): int { return (int) round(microtime(true) * 1000); }

// ---------------- base de datos (archivo JSON con bloqueo) ----------------
$DB = null; $LOCK = null;
function db_open(): void {
    global $DB, $LOCK;
    if (!is_dir(DATA_DIR) && !@mkdir(DATA_DIR, 0755, true)) fail(500, 'No se pudo crear la carpeta api/data. Revisá los permisos.');
    $LOCK = fopen(DATA_DIR . '/.lock', 'c');
    if (!$LOCK) fail(500, 'La carpeta api/data no tiene permiso de escritura.');
    flock($LOCK, LOCK_EX);
    db_load();
}
// Suelta el bloqueo mientras se descarga una lista larga, para que la app siga funcionando.
function db_unlock(): void { global $LOCK; flock($LOCK, LOCK_UN); }
function db_relock(): void { global $LOCK; flock($LOCK, LOCK_EX); db_load(); }
function db_load(): void {
    global $DB;
    $empty = ['admin' => null, 'adminSessions' => [], 'accounts' => [], 'sessions' => [], 'repos' => [], 'attempts' => []];
    $DB = $empty;
    if (is_file(DB_FILE)) {
        $raw = (string) file_get_contents(DB_FILE);
        if (strpos($raw, DB_GUARD) === 0) $raw = substr($raw, strlen(DB_GUARD));
        $data = json_decode($raw, true);
        if (is_array($data)) $DB = array_merge($empty, $data);
    }
}
function db_save(): void {
    global $DB;
    $tmp = DB_FILE . '.tmp';
    $json = json_encode($DB, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    if (file_put_contents($tmp, DB_GUARD . $json) === false || !rename($tmp, DB_FILE)) {
        fail(500, 'No se pudieron guardar los datos. Revisá los permisos de api/data.');
    }
}

// Los títulos de cada repositorio van en su propio archivo (data/repo-<id>.php) y la app recibe
// un catálogo liviano ya armado (data/catalog.php). Así responde rápido aunque haya miles de títulos.
function store_write(string $file, $data): void {
    $tmp = $file . '.tmp';
    if (file_put_contents($tmp, DB_GUARD . json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES)) === false || !rename($tmp, $file)) {
        fail(500, 'No se pudieron guardar los datos. Revisá los permisos de api/data.');
    }
}
function store_raw(string $file): ?string {
    if (!is_file($file)) return null;
    $raw = (string) file_get_contents($file);
    return strpos($raw, DB_GUARD) === 0 ? substr($raw, strlen(DB_GUARD)) : $raw;
}
function repo_file(string $id): string { return DATA_DIR . '/repo-' . preg_replace('/[^a-z0-9]/', '', $id) . '.php'; }
function repo_items(string $id): array { $d = json_decode((string) store_raw(repo_file($id)), true); return is_array($d) ? $d : []; }
function repo_store(array &$repo, array $items): void {
    store_write(repo_file($repo['id']), $items);
    $repo['count'] = count($items);
    unset($repo['items']);
}
function light_item(array $it, array $rp): array {
    $eps = $it['episodes'] ?? [];
    $seasons = [];
    foreach ($eps as $e) $seasons[$e['season']] = true;
    $out = ['id' => $rp['id'] . ':' . $it['id'], 'repoId' => $rp['id'], 'repoName' => $rp['name'], 'title' => $it['title'], 'type' => $it['type'],
        'year' => $it['year'], 'age' => $it['age'], 'duration' => $it['duration'], 'description' => $it['description'], 'genres' => $it['genres'],
        'poster' => $it['poster'], 'backdrop' => $it['backdrop'], 'trailer' => $it['trailer'], 'featured' => $it['featured']];
    if ($eps) { $out['seasons'] = count($seasons); $out['episodeCount'] = count($eps); }
    else { $out['video'] = $it['video']; if (!empty($it['subtitles'])) $out['subtitles'] = $it['subtitles']; }
    return $out;
}
function catalog_rebuild(): void {
    global $DB;
    $repos = []; $items = [];
    foreach ($DB['repos'] as $rp) {
        if (!$rp['enabled']) continue;
        $repos[] = ['id' => $rp['id'], 'name' => $rp['name']];
        foreach (repo_items($rp['id']) as $it) $items[] = light_item($it, $rp);
    }
    store_write(DATA_DIR . '/catalog.php', ['repos' => $repos, 'items' => $items, 'builtAt' => now_ms()]);
}
function db_migrate(): void {
    global $DB;
    $changed = false;
    foreach ($DB['repos'] as &$rp) {
        if (!array_key_exists('items', $rp)) continue;
        $items = is_array($rp['items']) ? $rp['items'] : [];
        // Listas M3U importadas con una versión anterior: sacar los canales en vivo.
        if (($rp['format'] ?? '') === 'm3u') {
            $before = count($items);
            $items = array_values(array_filter($items, function ($it) {
                if (($it['type'] ?? '') !== 'movie') return true;
                $e = ['video' => (string) ($it['video'] ?? ''), 'group' => (string) ($it['genres'][0] ?? ''), 'live' => false];
                return m3u_kind($e, false, !empty($it['year'])) !== 'live';
            }));
            $rp['skippedLive'] = ($rp['skippedLive'] ?? 0) + $before - count($items);
        }
        repo_store($rp, $items);
        $changed = true;
    }
    unset($rp);
    if ($changed) { db_save(); catalog_rebuild(); }
}

// ---------------- utilidades ----------------
function body(): array {
    static $b = null;
    if ($b === null) {
        $b = json_decode((string) file_get_contents('php://input'), true);
        if (!is_array($b)) $b = [];
    }
    return $b;
}
function rid(): string { return bin2hex(random_bytes(8)); }
function new_token(): string { return rtrim(strtr(base64_encode(random_bytes(32)), '+/', '-_'), '='); }
function hash_token(string $t): string { return hash('sha256', $t); }
function norm_code($c): string { return preg_replace('/[^A-Z0-9]/', '', strtoupper((string) $c)); }
function new_code(): string {
    $s = '';
    for ($i = 0; $i < 8; $i++) $s .= CODE_CHARS[random_int(0, strlen(CODE_CHARS) - 1)];
    return substr($s, 0, 4) . '-' . substr($s, 4);
}
function unique_code(?string $exceptId = null): string {
    global $DB;
    do {
        $c = new_code();
        $dup = false;
        foreach ($DB['accounts'] as $a) if ($a['id'] !== $exceptId && norm_code($a['code']) === norm_code($c)) $dup = true;
    } while ($dup);
    return $c;
}
function client_ip(): string { return $_SERVER['REMOTE_ADDR'] ?? '?'; }
function rate_limit(string $what): void {
    global $DB;
    $key = client_ip() . '|' . $what;
    $now = now_ms();
    $list = array_values(array_filter($DB['attempts'][$key] ?? [], function ($t) use ($now) { return $now - $t < 600000; }));
    if (count($list) >= 10) fail(429, 'Demasiados intentos. Probá de nuevo en unos minutos.');
    $list[] = $now;
    $DB['attempts'][$key] = $list;
    // limpieza de entradas viejas
    foreach ($DB['attempts'] as $k => $v) if (!$v || $now - max($v) > 600000) unset($DB['attempts'][$k]);
    db_save();
}
function token_from_request(): string {
    if (!empty($_SERVER['HTTP_X_FF_TOKEN'])) return (string) $_SERVER['HTTP_X_FF_TOKEN'];
    $h = $_SERVER['HTTP_AUTHORIZATION'] ?? $_SERVER['REDIRECT_HTTP_AUTHORIZATION'] ?? '';
    return strpos($h, 'Bearer ') === 0 ? substr($h, 7) : '';
}
function find_session(string $listName): ?int {
    global $DB;
    $t = token_from_request();
    if ($t === '') return null;
    $h = hash_token($t);
    foreach ($DB[$listName] as $i => $s) {
        if (hash_equals($s['tokenHash'], $h) && $s['expiresAt'] > now_ms()) return $i;
    }
    return null;
}
function new_session(string $listName, array $extra = []): string {
    global $DB;
    $t = new_token();
    $DB[$listName] = array_values(array_filter($DB[$listName], function ($s) { return $s['expiresAt'] > now_ms(); }));
    $DB[$listName][] = array_merge(['tokenHash' => hash_token($t), 'createdAt' => now_ms(), 'expiresAt' => now_ms() + SESSION_DAYS * 86400000], $extra);
    return $t;
}
function require_admin(): void {
    if (find_session('adminSessions') === null) fail(401, 'Sesión de administrador inválida.');
}
function &require_user(): array {
    global $DB;
    $i = find_session('sessions');
    $acc = null;
    if ($i !== null) foreach ($DB['accounts'] as $k => $a) if ($a['id'] === $DB['sessions'][$i]['accountId']) $acc = $k;
    if ($acc === null || !$DB['accounts'][$acc]['enabled']) fail(401, 'Tu sesión terminó. Ingresá tu código de nuevo.');
    $exp = $DB['accounts'][$acc]['expiresAt'] ?? null;
    if ($exp && $exp < now_ms()) fail(401, 'Tu cuenta venció.');
    return $DB['accounts'][$acc];
}
function &find_by_id(string $list, string $id): array {
    global $DB;
    foreach ($DB[$list] as $k => $x) if ($x['id'] === $id) return $DB[$list][$k];
    fail(404, $list === 'repos' ? 'Repositorio no encontrado.' : 'Cuenta no encontrada.');
}
function public_account(array $a): array {
    global $DB;
    $devices = 0;
    foreach ($DB['sessions'] as $s) if ($s['accountId'] === $a['id'] && $s['expiresAt'] > now_ms()) $devices++;
    return ['id' => $a['id'], 'name' => $a['name'], 'code' => $a['code'], 'enabled' => $a['enabled'], 'createdAt' => $a['createdAt'],
        'expiresAt' => $a['expiresAt'] ?? null, 'lastLogin' => $a['lastLogin'] ?? null, 'devices' => $devices];
}
function public_repo(array $r): array {
    return ['id' => $r['id'], 'name' => $r['name'], 'description' => $r['description'], 'url' => $r['url'], 'source' => $r['source'], 'format' => $r['format'] ?? 'json',
        'enabled' => $r['enabled'], 'count' => $r['count'] ?? 0, 'skippedLive' => $r['skippedLive'] ?? 0, 'errors' => $r['errors'], 'createdAt' => $r['createdAt'], 'updatedAt' => $r['updatedAt']];
}

// ---------------- formato de repositorio (igual que server/repo.js) ----------------
function str_field($v, int $max = 2000): string { return is_string($v) ? mb_substr(trim($v), 0, $max) : ''; }
function is_url(string $v): bool { return (bool) preg_match('#^https?://\S+$#i', $v); }
function slugify(string $s): string {
    $s = mb_strtolower($s);
    $s = strtr($s, ['á'=>'a','é'=>'e','í'=>'i','ó'=>'o','ú'=>'u','ü'=>'u','ñ'=>'n','à'=>'a','è'=>'e','ì'=>'i','ò'=>'o','ù'=>'u','ç'=>'c','ã'=>'a','õ'=>'o','â'=>'a','ê'=>'e','ô'=>'o']);
    return trim(preg_replace('/[^a-z0-9]+/', '-', $s), '-');
}
function subs_field($v): array {
    $out = [];
    if (!is_array($v)) return $out;
    foreach (array_slice(array_values($v), 0, 12) as $i => $s) {
        if (is_string($s)) $s = ['url' => $s];
        if (!is_array($s)) continue;
        $u = str_field($s['url'] ?? ($s['src'] ?? null));
        if (!is_url($u)) continue;
        $out[] = ['url' => $u, 'label' => str_field($s['label'] ?? null, 40) ?: 'Subtítulos ' . ($i + 1), 'lang' => str_field($s['lang'] ?? null, 10)];
    }
    return $out;
}
function pos_int($v, int $def): int { return (is_int($v) && $v > 0) ? $v : $def; }
const CS_MSG = 'Esta URL es un repositorio de extensiones de CloudStream (archivos .cs3). FrancoFlix no ejecuta extensiones: usa su propio formato, un JSON con "name" y la lista "items" de títulos con el enlace a cada video. Mirá el ejemplo en repo-ejemplo.json.';
function is_cloudstream_repo($json): bool {
    if (!is_array($json)) return false;
    $isList = array_keys($json) === range(0, count($json) - 1);
    if (!$isList && (isset($json['pluginLists']) || array_key_exists('manifestVersion', $json))) return true;
    if ($isList) foreach ($json as $p) if (is_array($p) && is_string($p['url'] ?? null) && preg_match('/\.cs3(\?|$)/i', $p['url'])) return true;
    return false;
}
function parse_repo($json): array {
    if (is_cloudstream_repo($json)) fail(400, CS_MSG);
    if (!is_array($json) || ($json && array_keys($json) === range(0, count($json) - 1))) fail(400, 'El repositorio debe ser un objeto JSON con "name" e "items".');
    $list = (isset($json['items']) && is_array($json['items'])) ? $json['items'] : ((isset($json['titles']) && is_array($json['titles'])) ? $json['titles'] : null);
    if ($list === null) fail(400, 'Falta la lista "items" con los títulos.');
    $errors = []; $items = []; $seen = [];
    foreach (array_slice(array_values($list), 0, MAX_ITEMS) as $idx => $raw) {
        $raw = is_array($raw) ? $raw : [];
        $title = str_field($raw['title'] ?? null, 200);
        if ($title === '') { $errors[] = 'Título #' . ($idx + 1) . ': falta "title".'; continue; }
        $episodes = [];
        if (isset($raw['episodes']) && is_array($raw['episodes'])) {
            foreach (array_values($raw['episodes']) as $i => $e) {
                $e = is_array($e) ? $e : [];
                $v = str_field($e['video'] ?? null);
                if (!is_url($v)) continue;
                $episodes[] = ['season' => pos_int($e['season'] ?? null, 1), 'episode' => pos_int($e['episode'] ?? null, $i + 1),
                    'title' => str_field($e['title'] ?? null, 200) ?: 'Episodio ' . ($i + 1), 'description' => str_field($e['description'] ?? null),
                    'duration' => str_field($e['duration'] ?? null, 40), 'video' => $v, 'subtitles' => subs_field($e['subtitles'] ?? null)];
            }
        }
        $video = str_field($raw['video'] ?? null);
        if (!is_url($video) && !$episodes) { $errors[] = "\"$title\": necesita \"video\" (URL) o una lista \"episodes\"."; continue; }
        $genres = [];
        if (isset($raw['genres']) && is_array($raw['genres'])) {
            foreach ($raw['genres'] as $g) { $g = str_field($g, 40); if ($g !== '') $genres[] = $g; }
            $genres = array_slice($genres, 0, 8);
        }
        $poster = str_field($raw['poster'] ?? null); $backdrop = str_field($raw['backdrop'] ?? null); $trailer = str_field($raw['trailer'] ?? null);
        $id = slugify(str_field($raw['id'] ?? null, 80) ?: $title) ?: 't' . $idx;
        while (isset($seen[$id])) $id .= '-2';
        $seen[$id] = true;
        $items[] = [
            'id' => $id, 'title' => $title,
            'type' => $episodes ? 'series' : ((($raw['type'] ?? '') === 'series') ? 'series' : 'movie'),
            'year' => is_int($raw['year'] ?? null) ? $raw['year'] : null,
            'age' => str_field($raw['age'] ?? null, 10), 'duration' => str_field($raw['duration'] ?? null, 40),
            'description' => str_field($raw['description'] ?? null), 'genres' => $genres,
            'poster' => is_url($poster) ? $poster : '', 'backdrop' => is_url($backdrop) ? $backdrop : '',
            'trailer' => is_url($trailer) ? $trailer : '', 'video' => is_url($video) ? $video : '',
            'episodes' => $episodes, 'featured' => ($raw['featured'] ?? null) === true, 'subtitles' => subs_field($raw['subtitles'] ?? null),
        ];
    }
    return ['name' => str_field($json['name'] ?? null, 80) ?: 'Repositorio sin nombre', 'description' => str_field($json['description'] ?? null, 300),
        'items' => $items, 'errors' => array_slice($errors, 0, 50)];
}
// ---------------- listas M3U / M3U8 ----------------
// FrancoFlix es solo para películas y series: los canales en vivo de una lista M3U se descartan.
const VOD_EXT = 'mp4|mkv|avi|mov|webm|m4v|wmv|flv|mpg|mpeg|3gp|divx|xvid';
const EP_PATTERNS = [
    '/^(.*?)[\s._\-:|]*\b[Ss](\d{1,2})[\s._-]*[Ee](\d{1,3})\b/u',
    '/^(.*?)[\s._\-:|]*\b(\d{1,2})x(\d{1,3})\b/u',
    '/^(.*?)[\s._\-:|]*\bT(\d{1,2})[\s._-]*E(\d{1,3})\b/iu',
    '/^(.*?)[\s._\-:|]*\bTemporada\s*(\d{1,2})[\s._\-:|]*(?:Episodio|Cap[ií]tulo|Cap\.?)\s*(\d{1,3})\b/iu',
];
function is_m3u(string $text): bool { return (bool) preg_match('/^\xEF?\xBB?\xBF?\s*#EXTM3U/i', $text); }
function m3u_clean_title(string $t): string {
    $t = preg_replace('/^\s*(?:\|[^|]{1,8}\|\s*|\[[^\]]{1,8}\]\s*|[A-Z]{2,3}\s*[:|]\s+|[A-Z]{2,3}\s+-\s+)/u', '', $t);
    $t = preg_replace('/\s*\b(?:4K|UHD|FHD|HD|SD|1080p|720p|2160p|HEVC|H\.?265|x265|x264|MULTI|LAT|LATINO|CAST|SUB|VOSE|DUAL)\b\s*$/iu', '', $t);
    return trim(preg_replace('/\s{2,}/u', ' ', $t));
}
function m3u_clean_group(string $g): string {
    $c = trim(preg_replace('/^\s*(?:vod|pel[ií]culas?|movies?|films?|series?|tv\s*shows?|cine)\s*[|:\-–]+\s*/iu', '', $g));
    $c = trim(preg_replace('/\s*[|:\-–]+\s*(?:vod|pel[ií]culas?|movies?|series?)\s*$/iu', '', $c));
    return $c !== '' ? $c : $g;
}
/** 'movie', 'series' o 'live'. */
function m3u_kind(array $e, bool $episode, bool $hasYear): string {
    $path = strtolower(rawurldecode((string) parse_url($e['video'], PHP_URL_PATH)));
    if (preg_match('#/(movie|movies|vod|pelicula|peliculas|film|films)/#', $path)) return 'movie';
    if (preg_match('#/(series|serie|tvshows?)/#', $path)) return 'series';
    if (preg_match('#/(live|channel|channels|canal|canales|tv)/#', $path)) return 'live';
    $ext = preg_match('/\.([a-z0-9]{2,5})$/', $path, $m) ? $m[1] : '';
    if ($ext !== '' && preg_match('/^(' . VOD_EXT . ')$/', $ext)) return $episode ? 'series' : 'movie';
    if ($ext === 'ts' || !empty($e['live'])) return 'live';
    $g = $e['group'];
    if (preg_match('/\b(canal|canales|channels?|live|en vivo|24\/7|tv en vivo|deportes|sports|noticias|news|radio)\b/iu', $g)) return 'live';
    if ($episode) return 'series';
    if ($hasYear || preg_match('/pel[ií]cul|movie|film|vod|cine|estreno/iu', $g)) return 'movie';
    return 'live';
}
function m3u_to_repo(string $text, string $fallbackName): array {
    $text = preg_replace('/^\xEF\xBB\xBF/', '', $text);
    $name = $fallbackName; $pending = null; $group = ''; $entries = 0; $skipped = 0;
    $items = []; $series = []; $seenVideo = [];
    $tok = strtok($text, "\r\n");
    while ($tok !== false) {
        $line = trim($tok);
        $tok = strtok("\r\n");
        if ($line === '') continue;
        if (stripos($line, '#PLAYLIST:') === 0) { $name = trim(substr($line, 10)) ?: $name; continue; }
        if (stripos($line, '#EXTGRP:') === 0) { $group = trim(substr($line, 8)); continue; }
        if (stripos($line, '#EXTINF:') === 0) {
            $attrs = [];
            if (preg_match_all('/([\w-]+)="([^"]*)"/', $line, $mm, PREG_SET_ORDER)) foreach ($mm as $a) $attrs[strtolower($a[1])] = $a[2];
            $rest = preg_replace('/([\w-]+)="[^"]*"/', '', substr($line, 8));
            $comma = strpos($rest, ',');
            $title = $comma !== false ? trim(substr($rest, $comma + 1)) : '';
            if ($title === '') $title = $attrs['tvg-name'] ?? '';
            $dur = (int) $rest;
            $live = !empty($attrs['tvg-chno']) || !empty($attrs['catchup']) || !empty($attrs['catchup-source']) || !empty($attrs['timeshift']) || ($dur === -1 && !empty($attrs['tvg-id']));
            $pending = ['title' => $title, 'logo' => $attrs['tvg-logo'] ?? '', 'group' => $attrs['group-title'] ?? $group, 'live' => $live];
            continue;
        }
        if ($line[0] === '#') continue;
        if (!preg_match('#^https?://#i', $line)) { $pending = null; continue; }
        $e = $pending ?: ['title' => '', 'logo' => '', 'group' => $group, 'live' => false];
        $pending = null;
        $entries++;
        $e['video'] = $line;
        if ($e['title'] === '') {
            $file = rawurldecode(basename(explode('?', $line)[0]));
            $e['title'] = preg_replace('/\.[a-z0-9]{2,4}$/i', '', $file) ?: 'Video';
        }
        $title = m3u_clean_title($e['title']);
        if ($title === '') $title = $e['title'];
        $m = null;
        foreach (EP_PATTERNS as $re) {
            if (preg_match($re, $title, $mm, PREG_OFFSET_CAPTURE) && trim($mm[1][0]) !== '') { $m = $mm; break; }
        }
        $year = null; $clean = $title;
        if (!$m && preg_match('/^(.*?)\s*(?:[(\[](\d{4})[)\]]|[-–]\s*(\d{4}))\s*$/u', $title, $ym)) {
            $y = (int) ($ym[2] !== '' ? $ym[2] : ($ym[3] ?? 0));
            if ($y >= 1900 && $y <= 2100 && trim($ym[1]) !== '') { $clean = trim($ym[1]); $year = $y; }
        }
        $kind = m3u_kind($e, (bool) $m, $year !== null);
        if ($kind === 'live') { $skipped++; continue; }
        if (isset($seenVideo[$line])) continue;
        $seenVideo[$line] = true;
        $genre = $e['group'] !== '' ? m3u_clean_group($e['group']) : '';
        if ($m) {
            $show = trim(preg_replace('/[\s._\-:|]+$/u', '', $m[1][0]));
            $syear = null;
            if (preg_match('/^(.*?)\s*[(\[](\d{4})[)\]]\s*$/u', $show, $sy)) { $show = trim($sy[1]); $syear = (int) $sy[2]; }
            $key = mb_strtolower($show);
            if (!isset($series[$key])) {
                $series[$key] = count($items);
                $items[] = ['title' => $show, 'type' => 'series', 'year' => $syear, 'poster' => $e['logo'], 'genres' => $genre !== '' ? [$genre] : [], 'episodes' => []];
            }
            $k = $series[$key];
            if ($items[$k]['poster'] === '' && $e['logo'] !== '') $items[$k]['poster'] = $e['logo'];
            $after = substr($title, $m[0][1] + strlen($m[0][0]));
            $epTitle = trim(preg_replace('/^[\s._\-:|]+/u', '', $after));
            $ep = (int) $m[3][0];
            $items[$k]['episodes'][] = ['season' => max(1, (int) $m[2][0]), 'episode' => max(1, $ep), 'title' => $epTitle !== '' ? $epTitle : "Episodio $ep", 'video' => $line];
        } else {
            $item = ['title' => $clean, 'type' => 'movie', 'year' => $year, 'poster' => $e['logo'], 'genres' => $genre !== '' ? [$genre] : [], 'video' => $line];
            if ($kind === 'series') { $item['type'] = 'series'; $item['video'] = ''; $item['episodes'] = [['season' => 1, 'episode' => 1, 'title' => 'Episodio 1', 'video' => $line]]; }
            $items[] = $item;
        }
    }
    foreach ($items as &$it) {
        if (!empty($it['episodes'])) usort($it['episodes'], function ($a, $b) { return [$a['season'], $a['episode']] <=> [$b['season'], $b['episode']]; });
    }
    unset($it);
    $desc = 'Lista M3U: ' . count($items) . ' títulos';
    if ($skipped) $desc .= " ($skipped canales en vivo descartados)";
    return ['name' => $name, 'description' => $desc, 'items' => $items, 'skippedLive' => $skipped, 'm3uEntries' => $entries];
}
function parse_text(string $text, string $fallbackName): array {
    $text = preg_replace('/^\xEF\xBB\xBF/', '', $text);
    if (is_m3u($text)) {
        $m3u = m3u_to_repo($text, $fallbackName);
        unset($text);
        if (!$m3u['items']) {
            fail(400, $m3u['skippedLive']
                ? 'La lista solo tiene canales en vivo (' . $m3u['skippedLive'] . '). FrancoFlix muestra únicamente películas y series, así que no se agregó nada.'
                : 'La lista M3U no tiene enlaces a películas o series.');
        }
        return array_merge(parse_repo($m3u), ['format' => 'm3u', 'skippedLive' => $m3u['skippedLive']]);
    }
    $json = json_decode($text, true);
    if ($json === null) {
        fail(400, preg_match('/^\s*</', $text)
            ? 'Esa URL devuelve una página web, no una lista. Usá el enlace directo al archivo .json o .m3u (en GitHub, el botón "Raw").'
            : 'El contenido no es un JSON válido ni una lista M3U (debe empezar con #EXTM3U).');
    }
    return array_merge(parse_repo($json), ['format' => 'json']);
}

function fetch_repo(string $url): array {
    if (!is_url($url)) fail(400, 'La URL debe empezar con http:// o https://');
    $text = null; $status = 0;
    if (function_exists('curl_init')) {
        $ch = curl_init($url);
        curl_setopt_array($ch, [CURLOPT_RETURNTRANSFER => true, CURLOPT_FOLLOWLOCATION => true, CURLOPT_MAXREDIRS => 5,
            CURLOPT_TIMEOUT => 240, CURLOPT_CONNECTTIMEOUT => 20, CURLOPT_HTTPHEADER => ['Accept: application/json, audio/x-mpegurl, application/vnd.apple.mpegurl, text/plain, */*'], CURLOPT_ENCODING => '',
            CURLOPT_USERAGENT => 'FrancoFlix/1.0', CURLOPT_PROTOCOLS => CURLPROTO_HTTP | CURLPROTO_HTTPS]);
        $text = curl_exec($ch);
        $status = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
        $errno = curl_errno($ch);
        $err = curl_error($ch);
        curl_close($ch);
        if ($text === false) {
            $why = [6 => 'no se encontró ese dominio', 7 => 'el sitio no responde', 28 => 'se agotó el tiempo de espera',
                35 => 'falló la conexión segura (SSL)', 60 => 'el certificado SSL del sitio no es válido'][$errno] ?? $err;
            fail(400, 'No se pudo descargar el repositorio: ' . $why . '.');
        }
    } elseif (ini_get('allow_url_fopen')) {
        $ctx = stream_context_create(['http' => ['timeout' => 240, 'header' => "Accept: application/json\r\nUser-Agent: FrancoFlix/1.0\r\n", 'ignore_errors' => true]]);
        $text = @file_get_contents($url, false, $ctx);
        if ($text === false) fail(400, 'No se pudo descargar el repositorio.');
        $status = 200;
        if (isset($http_response_header[0]) && preg_match('#\s(\d{3})\s#', $http_response_header[0], $m)) $status = (int) $m[1];
    } else {
        fail(400, 'Este hosting no permite descargar URLs (falta cURL). Usá la opción "Pegar JSON".');
    }
    if ($status >= 400) fail(400, "No se pudo descargar: el servidor respondió $status" . ($status === 404 ? ' (no existe el archivo en esa URL)' : '') . '.');
    if (strlen($text) > 150000000) fail(400, 'El archivo es demasiado grande (máx. 150 MB).');
    $file = preg_replace('/\.[a-z0-9]{2,5}$/i', '', rawurldecode(basename(explode('?', $url)[0])));
    return parse_text($text, $file !== '' ? $file : 'Lista M3U');
}

// ---------------- rutas ----------------
$r = $_GET['r'] ?? '';
if ($r === '' && !empty($_SERVER['PATH_INFO'])) $r = $_SERVER['PATH_INFO'];
$r = '/' . ltrim((string) $r, '/');
$m = $_SERVER['REQUEST_METHOD'];
// PATCH/DELETE pueden venir como POST + X-FF-Method (servidores o firewalls que los bloquean).
$override = strtoupper((string) ($_SERVER['HTTP_X_FF_METHOD'] ?? ''));
if ($m === 'POST' && in_array($override, ['PATCH', 'DELETE', 'PUT'], true)) $m = $override;
$parts = explode('/', trim($r, '/'));

db_open();
db_migrate();

// ----- prueba de conexión: abrí api/index.php?r=/ping en el navegador -----
if ($r === '/ping') {
    $w = is_writable(DATA_DIR);
    send(200, ['ok' => true, 'app' => 'FrancoFlix', 'php' => PHP_VERSION, 'curl' => function_exists('curl_init'),
        'datos_escribibles' => $w, 'administrador_creado' => (bool) $DB['admin'], 'recuperacion_pendiente' => reset_file() !== null,
        'mensaje' => $w ? 'El servidor de FrancoFlix funciona.' : 'Falta permiso de escritura en api/data.']);
}

// ----- administrador -----
// Para recuperar el acceso: crear el archivo api/data/reset.txt (con el administrador de archivos de aaPanel).
// El panel vuelve a pedir crear usuario y contraseña; las cuentas y los repositorios se conservan.
function reset_file(): ?string {
    foreach (['reset.txt', 'RESET.txt', 'reset', 'RESET', 'Reset.txt'] as $f) if (is_file(DATA_DIR . '/' . $f)) return DATA_DIR . '/' . $f;
    return null;
}
function admin_user(): string { global $DB; return (string) ($DB['admin']['user'] ?? 'admin'); }
function norm_user($u): string { return mb_strtolower(trim((string) $u)); }
if ($r === '/admin/status' && $m === 'GET') {
    send(200, ['needsSetup' => !$DB['admin'] || reset_file() !== null, 'reset' => $DB['admin'] && reset_file() !== null,
        'loggedIn' => find_session('adminSessions') !== null, 'app' => 'FrancoFlix']);
}
if ($r === '/admin/setup' && $m === 'POST') {
    rate_limit('setup');
    $reset = reset_file();
    if ($DB['admin'] && $reset === null) fail(409, 'El administrador ya fue creado. Ingresá con tu usuario y contraseña.');
    $b = body();
    $user = trim((string) ($b['user'] ?? ''));
    if ($user === '') $user = 'admin';
    if (mb_strlen($user) > 40) fail(400, 'El usuario es demasiado largo.');
    $pw = $b['password'] ?? null;
    if (!is_string($pw) || strlen($pw) < 6) fail(400, 'La contraseña debe tener al menos 6 caracteres.');
    $DB['admin'] = ['user' => $user, 'hash' => password_hash($pw, PASSWORD_DEFAULT)];
    $DB['adminSessions'] = [];
    $t = new_session('adminSessions');
    db_save();
    if ($reset !== null) @unlink($reset);
    send(200, ['token' => $t, 'user' => $user]);
}
if ($r === '/admin/login' && $m === 'POST') {
    $b = body();
    $key = client_ip() . '|admin-login';
    $now = now_ms();
    $fails = array_values(array_filter($DB['attempts'][$key] ?? [], function ($t) use ($now) { return $now - $t < 600000; }));
    if (count($fails) >= 10) fail(429, 'Demasiados intentos fallidos. Esperá 10 minutos y probá de nuevo.');
    $pw = $b['password'] ?? null;
    $userOk = !isset($b['user']) || norm_user($b['user']) === '' || norm_user($b['user']) === norm_user(admin_user());
    if (!$DB['admin'] || !is_string($pw) || !$userOk || !password_verify($pw, $DB['admin']['hash'])) {
        $fails[] = $now;
        $DB['attempts'][$key] = $fails;
        db_save();
        fail(401, $DB['admin'] ? 'Usuario o contraseña incorrectos.' : 'Todavía no se creó el administrador.');
    }
    unset($DB['attempts'][$key]);
    if (empty($DB['admin']['user'])) $DB['admin']['user'] = trim((string) ($b['user'] ?? '')) ?: 'admin';
    $t = new_session('adminSessions');
    db_save();
    send(200, ['token' => $t, 'user' => admin_user()]);
}
if ($r === '/admin/me' && $m === 'GET') { require_admin(); send(200, ['user' => admin_user()]); }
if ($r === '/admin/logout' && $m === 'POST') {
    require_admin();
    $h = hash_token(token_from_request());
    $DB['adminSessions'] = array_values(array_filter($DB['adminSessions'], function ($s) use ($h) { return $s['tokenHash'] !== $h; }));
    db_save();
    send(200, ['ok' => true]);
}
if ($r === '/admin/password' && $m === 'POST') {
    require_admin();
    $b = body();
    if (!password_verify((string) ($b['current'] ?? ''), $DB['admin']['hash'])) fail(400, 'La contraseña actual no es correcta.');
    $pw = $b['password'] ?? null;
    $user = trim((string) ($b['user'] ?? '')) ?: admin_user();
    if (($pw === null || $pw === '') && isset($b['user'])) { $DB['admin']['user'] = $user; db_save(); send(200, ['ok' => true, 'user' => $user]); }
    if (!is_string($pw) || strlen($pw) < 6) fail(400, 'La contraseña nueva debe tener al menos 6 caracteres.');
    $DB['admin'] = ['user' => $user, 'hash' => password_hash($pw, PASSWORD_DEFAULT)];
    db_save();
    send(200, ['ok' => true]);
}

// cuentas
if ($parts[0] === 'admin' && ($parts[1] ?? '') === 'accounts') {
    require_admin();
    $id = $parts[2] ?? null;
    if (!$id && $m === 'GET') send(200, array_map('public_account', $DB['accounts']));
    if (!$id && $m === 'POST') {
        $b = body();
        $name = mb_substr(trim((string) ($b['name'] ?? '')), 0, 60);
        if ($name === '') fail(400, 'Poné un nombre para la cuenta.');
        $days = (float) ($b['days'] ?? 0);
        $acc = ['id' => rid(), 'name' => $name, 'code' => unique_code(), 'enabled' => true, 'createdAt' => now_ms(),
            'expiresAt' => $days > 0 ? now_ms() + (int) ($days * 86400000) : null];
        $DB['accounts'][] = $acc;
        db_save();
        send(200, public_account($acc));
    }
    if ($id && $m === 'PATCH') {
        $acc = &find_by_id('accounts', $id);
        $b = body();
        if (isset($b['enabled']) && is_bool($b['enabled'])) $acc['enabled'] = $b['enabled'];
        if (isset($b['name']) && is_string($b['name']) && trim($b['name']) !== '') $acc['name'] = mb_substr(trim($b['name']), 0, 60);
        if (array_key_exists('days', $b)) { $d = (float) $b['days']; $acc['expiresAt'] = $d > 0 ? now_ms() + (int) ($d * 86400000) : null; }
        if (!empty($b['regenerate']) || !empty($b['logoutAll'])) {
            if (!empty($b['regenerate'])) $acc['code'] = unique_code($acc['id']);
            $DB['sessions'] = array_values(array_filter($DB['sessions'], function ($s) use ($id) { return $s['accountId'] !== $id; }));
        }
        db_save();
        send(200, public_account($acc));
    }
    if ($id && $m === 'DELETE') {
        $DB['accounts'] = array_values(array_filter($DB['accounts'], function ($a) use ($id) { return $a['id'] !== $id; }));
        $DB['sessions'] = array_values(array_filter($DB['sessions'], function ($s) use ($id) { return $s['accountId'] !== $id; }));
        db_save();
        send(200, ['ok' => true]);
    }
}

// repositorios
if ($parts[0] === 'admin' && ($parts[1] ?? '') === 'repos') {
    require_admin();
    @set_time_limit(600);
    @ini_set('memory_limit', '1536M');
    $id = $parts[2] ?? null; $sub = $parts[3] ?? null;
    if (!$id && $m === 'GET') send(200, array_map('public_repo', $DB['repos']));
    if (!$id && $m === 'POST') {
        $b = body();
        $url = trim((string) ($b['url'] ?? ''));
        $customName = mb_substr(trim((string) ($b['name'] ?? '')), 0, 80);
        db_unlock();
        if ($url !== '') { $parsed = fetch_repo($url); $source = 'url'; }
        elseif (!empty($b['json'])) {
            $parsed = is_string($b['json']) ? parse_text(trim($b['json']), $customName !== '' ? $customName : 'Lista M3U')
                : array_merge(parse_repo($b['json']), ['format' => 'json']);
            $source = 'manual';
        } else fail(400, 'Pegá la URL, el contenido JSON o la lista M3U.');
        db_relock();
        if ($customName !== '') $parsed['name'] = $customName;
        if (!$parsed['items']) fail(400, 'El repositorio no tiene ningún título válido. ' . implode(' ', array_slice($parsed['errors'], 0, 3)));
        $items = $parsed['items']; unset($parsed['items']);
        $repo = array_merge(['id' => rid(), 'url' => $url, 'source' => $source, 'enabled' => true, 'createdAt' => now_ms(), 'updatedAt' => now_ms(), 'customName' => $customName !== ''], $parsed);
        repo_store($repo, $items);
        $DB['repos'][] = $repo;
        db_save();
        catalog_rebuild();
        send(200, public_repo($repo));
    }
    if ($id && $sub === 'items' && $m === 'GET') {
        find_by_id('repos', $id);
        $items = repo_items($id);
        $out = [];
        foreach (array_slice($items, 0, 1000) as $it) {
            $n = count($it['episodes'] ?? []);
            unset($it['episodes']);
            if ($n) $it['episodeCount'] = $n;
            $out[] = $it;
        }
        send(200, ['total' => count($items), 'items' => $out]);
    }
    if ($id && $sub === 'refresh' && $m === 'POST') {
        $repo = find_by_id('repos', $id);
        if (!$repo['url']) fail(400, 'Este repositorio se cargó a mano; no tiene URL para actualizar.');
        db_unlock();
        $parsed = fetch_repo($repo['url']);
        db_relock();
        $repo = &find_by_id('repos', $id);
        if (!empty($repo['customName'])) unset($parsed['name']);
        $items = $parsed['items']; unset($parsed['items']);
        $repo = array_merge($repo, $parsed, ['updatedAt' => now_ms()]);
        repo_store($repo, $items);
        db_save();
        catalog_rebuild();
        send(200, public_repo($repo));
    }
    if ($id && !$sub && $m === 'PATCH') {
        $repo = &find_by_id('repos', $id);
        $b = body();
        if (isset($b['enabled']) && is_bool($b['enabled'])) $repo['enabled'] = $b['enabled'];
        db_save();
        catalog_rebuild();
        send(200, public_repo($repo));
    }
    if ($id && !$sub && $m === 'DELETE') {
        $DB['repos'] = array_values(array_filter($DB['repos'], function ($x) use ($id) { return $x['id'] !== $id; }));
        @unlink(repo_file($id));
        db_save();
        catalog_rebuild();
        send(200, ['ok' => true]);
    }
}

// ----- app (usuarios) -----
if ($r === '/login' && $m === 'POST') {
    rate_limit('login');
    $code = norm_code(body()['code'] ?? '');
    $found = null;
    if ($code !== '') foreach ($DB['accounts'] as $k => $a) if (norm_code($a['code']) === $code) $found = $k;
    if ($found === null) fail(401, 'Código incorrecto.');
    $acc = &$DB['accounts'][$found];
    if (!$acc['enabled']) fail(403, 'Esta cuenta está desactivada.');
    if (!empty($acc['expiresAt']) && $acc['expiresAt'] < now_ms()) fail(403, 'Esta cuenta venció.');
    $t = new_session('sessions', ['accountId' => $acc['id'], 'device' => mb_substr((string) ($_SERVER['HTTP_USER_AGENT'] ?? ''), 0, 160)]);
    $acc['lastLogin'] = now_ms();
    db_save();
    send(200, ['token' => $t, 'account' => ['name' => $acc['name']]]);
}
if ($r === '/me' && $m === 'GET') { $a = require_user(); send(200, ['name' => $a['name']]); }
if ($r === '/logout' && $m === 'POST') {
    require_user();
    $h = hash_token(token_from_request());
    $DB['sessions'] = array_values(array_filter($DB['sessions'], function ($s) use ($h) { return $s['tokenHash'] !== $h; }));
    db_save();
    send(200, ['ok' => true]);
}
if ($r === '/catalog' && $m === 'GET') {
    require_user();
    db_unlock();
    $raw = store_raw(DATA_DIR . '/catalog.php');
    if ($raw === null) { db_relock(); catalog_rebuild(); $raw = (string) store_raw(DATA_DIR . '/catalog.php'); }
    http_response_code(200);
    if (strlen($raw) > 4096 && extension_loaded('zlib') && !ini_get('zlib.output_compression')
        && strpos((string) ($_SERVER['HTTP_ACCEPT_ENCODING'] ?? ''), 'gzip') !== false) {
        header('Content-Encoding: gzip');
        header('Vary: Accept-Encoding');
        $raw = gzencode($raw, 5);
    }
    header('Content-Length: ' . strlen($raw));
    echo $raw;
    exit;
}
// Ficha completa de un título (con episodios): /title/<repoId>/<itemId>
if ($parts[0] === 'title' && $m === 'GET') {
    require_user();
    $repoId = $parts[1] ?? ''; $itemId = rawurldecode($parts[2] ?? '');
    if ($repoId === '' && isset($_GET['id'])) { $p = explode(':', (string) $_GET['id'], 2); $repoId = $p[0]; $itemId = $p[1] ?? ''; }
    $rp = null;
    foreach ($DB['repos'] as $x) if ($x['id'] === $repoId && $x['enabled']) $rp = $x;
    if (!$rp) fail(404, 'Este título ya no está disponible.');
    db_unlock();
    foreach (repo_items($rp['id']) as $it) {
        if ($it['id'] === $itemId) send(200, array_merge(light_item($it, $rp), ['video' => $it['video'], 'subtitles' => $it['subtitles'] ?? [], 'episodes' => $it['episodes'] ?? []]));
    }
    fail(404, 'Este título ya no está disponible.');
}

fail(404, 'No encontrado.');
