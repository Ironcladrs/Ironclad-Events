package com.ironcladrs.events;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;
import net.runelite.client.config.ConfigItem;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 * The automatic half of the plugin audit (docs/skills/plugin-audit/SKILL.md): the Plugin Hub's rules and our own consent
 * and game-thread rules, checked against the source on every build, so a breach fails before it
 * reaches a Hub PR. Each check names the rule it enforces; a failure lists every offending line.
 * Reading the source is fine in a test; reflection here is the test's, never the plugin's.
 */
public class HubRulesTest
{
    // ── Source access ────────────────────────────────────────────────────────
    private static final Path MAIN = Paths.get("src/main/java/com/ironcladrs/events");
    private static final String WARNING_CLAUSE = "a 3rd-party server not controlled or verified by RuneLite developers";

    private static Map<String, String> sources()
    {
        try (Stream<Path> files = Files.walk(MAIN))
        {
            Map<String, String> result = new TreeMap<>();
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList()))
            { result.put(MAIN.relativize(file).toString().replace('\\', '/'), new String(Files.readAllBytes(file), StandardCharsets.UTF_8)); }
            assertTrue("found the plugin's source", result.size() > 20);
            return result;
        }
        catch (IOException ex) { throw new AssertionError(ex); }
    }
    private static String read(String path)
    {
        try { return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8); }
        catch (IOException ex) { throw new AssertionError(ex); }
    }
    /** Code with comments and string contents blanked, so a rule never matches prose. */
    private static String code(String source)
    {
        String noBlock = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL).matcher(source).replaceAll(m -> m.group().replaceAll("[^\\n]", " "));
        String noLine = noBlock.replaceAll("//[^\\n]*", "");
        return noLine.replaceAll("\"(?:[^\"\\\\\\n]|\\\\.)*\"", "\"\"");
    }
    /** Every line in main code matching the pattern, as "file:line: text". */
    private static List<String> hits(Pattern pattern, boolean stripStrings, java.util.function.Predicate<String> fileFilter)
    {
        List<String> found = new ArrayList<>();
        sources().forEach((file, source) -> {
            if (!fileFilter.test(file)) { return; }
            String[] lines = (stripStrings ? code(source) : source).split("\n", -1);
            for (int i = 0; i < lines.length; i++) { if (pattern.matcher(lines[i]).find()) { found.add(file + ":" + (i + 1) + ": " + lines[i].trim()); } }
        });
        return found;
    }
    private static void none(String rule, List<String> found) { assertTrue(rule + "\n  " + String.join("\n  ", found), found.isEmpty()); }

    private static List<Method> configItems()
    { return Arrays.stream(IroncladEventsConfig.class.getDeclaredMethods()).filter(m -> m.isAnnotationPresent(ConfigItem.class)).collect(Collectors.toList()); }
    private static final IroncladEventsConfig DEFAULTS = new IroncladEventsConfig() {};

    // ── Hub: forbidden language features and APIs ────────────────────────────
    @Test public void noForbiddenLanguageFeatures()
    {
        none("Hub: no reflection, JNI/JNA, Unsafe, processes, class loading, code generation or Java serialization",
            hits(Pattern.compile("java\\.lang\\.reflect|getDeclaredField|getDeclaredMethod|\\.setAccessible\\(|Class\\.forName|ClassLoader|com\\.sun\\.jna|System\\.load|"
                + "sun\\.misc|Unsafe|ProcessBuilder|Runtime\\.getRuntime|java\\.lang\\.management|System\\.getenv|KeyboardFocusManager|java\\.awt\\.Robot|javax\\.script|javax\\.tools|ObjectInputStream|ObjectOutputStream|implements .*Serializable"), true, f -> true));
    }
    @Test public void runeLiteApiRules()
    {
        none("AGENTS.md: never Thread.sleep, java.awt.Desktop (use LinkBrowser), other HTTP clients, a new Gson or OkHttpClient, or raw file I/O",
            hits(Pattern.compile("Thread\\.sleep|java\\.awt\\.Desktop|HttpURLConnection|java\\.net\\.http|org\\.apache\\.http|new Gson\\(|new OkHttpClient\\(|"
                + "java\\.io\\.File\\b|FileInputStream|FileOutputStream|java\\.nio\\.file|JFileChooser|java\\.awt\\.Robot"), true, f -> true));
        none("AGENTS.md: one executor, owned by WorkExecutor", hits(Pattern.compile("Executors\\.|new Thread\\("), true, f -> !f.equals("capture/WorkExecutor.java")));
        none("AGENTS.md: log.info only for start and stop", hits(Pattern.compile("log\\.info\\("), true, f -> !f.equals("IroncladEventsPlugin.java")));
        assertTrue("log.info at most for start and stop", hits(Pattern.compile("log\\.info\\("), true, f -> true).size() <= 2);
        none("AGENTS.md: never a blocking OkHttp call; every request is enqueued", hits(Pattern.compile("\\.execute\\(\\)"), true, f -> true));
        sources().forEach((file, source) -> {
            int calls = count(code(source), "newCall("), enqueued = count(code(source), ".enqueue(");
            assertTrue(file + ": every newCall is enqueued (" + calls + " calls, " + enqueued + " enqueue)", enqueued >= calls);
        });
        List<String> menu = hits(Pattern.compile("\\.menuAction\\(|invokeMenuAction"), true, f -> true);
        assertEquals("Hub-accepted: exactly one menuAction, the collection log search toggle\n  " + String.join("\n  ", menu), 1, menu.size());
        assertTrue(menu.get(0), menu.get(0).startsWith("clog/CollectionLogReader.java"));
        none("Hub: no injected input or typed chat", hits(Pattern.compile("dispatchEvent\\(|KeyEvent\\(|MouseEvent\\(|setVarcStrValue\\(.*CHATINPUT|VarClientStr\\.CHATBOX"), true, f -> true));
        none("Template: nothing left from the example plugin", hits(Pattern.compile("com\\.example|ExamplePlugin|ExampleConfig"), false, f -> true));
        assertFalse("Template: no META-INF plugin services file", Files.exists(Paths.get("src/main/resources/META-INF/services/net.runelite.client.plugins.Plugin")));
    }
    @Test public void onlyEverTalksToIroncladrs()
    {
        none("Every URL in the plugin is https://ironcladrs.com (one fixed origin)",
            hits(Pattern.compile("\"(?i:https?|wss?|ftp)://(?!ironcladrs\\.com[/\"])"), false, f -> true));
        none("No plain-HTTP URL", hits(Pattern.compile("\"http://"), false, f -> true));
    }

    // ── Hub: third-party uploads are opt-in, with the warning ────────────────
    @Test public void everyUploadSwitchStartsOffWithTheWarning() throws Exception
    {
        Set<String> uploads = new HashSet<>(Arrays.asList(IroncladEventsConfig.UPLOAD_KEYS));
        assertEquals("UPLOAD_KEYS and UPLOAD_LABELS match", IroncladEventsConfig.UPLOAD_KEYS.length, IroncladEventsConfig.UPLOAD_LABELS.length);
        Set<String> warned = new HashSet<>();
        for (Method method : configItems())
        {
            ConfigItem item = method.getAnnotation(ConfigItem.class);
            if (!item.warning().isEmpty())
            {
                warned.add(item.keyName());
                assertTrue(item.keyName() + ": the warning names RuneLite's third-party server clause", item.warning().contains(WARNING_CLAUSE) && item.warning().contains("IP address"));
                assertEquals(item.keyName() + ": a switch with the warning starts off", Boolean.FALSE, method.invoke(DEFAULTS));
            }
        }
        Set<String> expected = new HashSet<>(uploads); expected.add("connect");
        assertEquals("exactly Connect and the upload switches carry the warning", expected, warned);
        for (String key : uploads) { assertFalse(key + " reads as off by default", IroncladEventsConfig.upload(DEFAULTS, key)); }
        // Every switch is wired: with every boolean on, each key must read as on.
        IroncladEventsConfig allOn = (IroncladEventsConfig) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{IroncladEventsConfig.class},
            (proxy, m, args) -> m.getReturnType() == boolean.class ? Boolean.TRUE : m.isDefault() ? null : null);
        for (String key : uploads) { assertTrue(key + " is read by IroncladEventsConfig.upload", IroncladEventsConfig.upload(allOn, key)); }
    }
    @Test public void theServerNeverTurnsOnAnUpload()
    {
        // Showing the clan's filters in the settings tab writes settings: only filters, never an upload or Connect (2026-11-30).
        for (String key : com.ironcladrs.events.filters.ClanCopy.KEYS)
        {
            assertFalse(key + ": the clan copy never writes an upload switch", Arrays.asList(IroncladEventsConfig.UPLOAD_KEYS).contains(key));
            assertNotEquals("the clan copy never writes Connect", "connect", key);
            // What a screenshot shows beyond the game is the member's own choice (2026-12-08).
            assertFalse(key + ": the clan copy never changes what a screenshot shows", Arrays.asList("screenshotFrame", "hidePrivateMessages").contains(key));
        }
        // The clan preset narrows; it is never read for an upload switch (audit SEC-1, PK loot).
        List<String> found = new ArrayList<>();
        sources().forEach((file, source) -> {
            if (!source.contains("clanPreset") && !file.equals("filters/Filters.java") && !file.equals("loot/LootPolicy.java")) { return; }
            if (file.startsWith("ui/ClanSettingsCard")) { source = source.replaceAll("(?s)UPLOAD_KEYS\\[.*?\\]", ""); }
            for (String key : IroncladEventsConfig.UPLOAD_KEYS) { if (source.contains("\"" + key + "\"")) { found.add(file + " reads upload switch \"" + key + "\" next to the clan preset"); } }
        });
        // Linking saves the key the member just approved on the site; nothing else outside the plugin writes config.
        for (String hit : hits(Pattern.compile("setConfiguration\\("), false, f -> !f.equals("IroncladEventsPlugin.java")))
        {
            // The clan copy writes only ClanCopy.KEYS, which the check above holds to filters (never an upload or Connect).
            if (hit.startsWith("filters/ClanCopy.java")) { continue; }
            if (!(hit.startsWith("sync/AccountLinker.java") && hit.contains("\"apiKey\""))) { found.add(hit); }
        }
        none("A server value never reads or writes an upload switch; only the member's confirmed clan-defaults action writes them", found);
        String plugin = read(MAIN.resolve("IroncladEventsPlugin.java").toString());
        assertTrue("clan defaults only ever write known upload keys", plugin.contains("allowed.retainAll(Arrays.asList(IroncladEventsConfig.UPLOAD_KEYS))"));
    }

    // ── Game thread: nothing per tick or chat line copies the payload ────────
    @Test public void handlersNeverCopyThePayload()
    {
        none("PERF-1: game-event code reads SessionState views, never the copying sync()/hello()/events() (Swing hand-off and SyncService excepted)",
            hits(Pattern.compile("state\\(\\)\\.(sync|hello|events)\\(\\)"), true, f -> !f.startsWith("ui/") && !f.equals("sync/SyncService.java")));
        none("PERF-1: rules are built only by the shared cache", hits(Pattern.compile("new (\\w+\\.)*(Filters|LootPolicy)\\("), true, f -> !f.equals("filters/Rules.java")));
        String consent = code(read(MAIN.resolve("queue/Consent.java").toString()));
        assertFalse("PERF-2: Consent only reads (no identity refresh)", consent.contains("refresh("));
        assertFalse("PERF-1: Consent never copies", consent.contains("deepCopy"));
        List<String> copies = new ArrayList<>();
        sources().forEach((file, source) -> { for (String body : subscriberBodies(code(source))) { if (body.contains("Quest.values()") || body.contains("getState(client)")) { copies.add(file + ": " + body.substring(0, Math.min(90, body.length())).replaceAll("\\s+", " ")); } } });
        none("PERF-4: no full quest read (a client script per quest) directly inside an @Subscribe handler", copies);
    }
    /** The bodies of every @Subscribe method in the code. */
    private static List<String> subscriberBodies(String code)
    {
        List<String> bodies = new ArrayList<>(); int at = 0;
        while ((at = code.indexOf("@Subscribe", at)) >= 0)
        {
            int open = code.indexOf('{', at); if (open < 0) { break; }
            int depth = 0, end = open;
            for (; end < code.length(); end++) { char c = code.charAt(end); if (c == '{') { depth++; } else if (c == '}' && --depth == 0) { break; } }
            bodies.add(code.substring(open, Math.min(end + 1, code.length()))); at = end;
        }
        return bodies;
    }

    // ── Uploads are never lost silently ──────────────────────────────────────
    @Test public void everyOutboxRemovalTellsItsOwner()
    {
        String outbox = code(read(MAIN.resolve("queue/Outbox.java").toString()));
        Matcher removal = Pattern.compile("entries\\.remove\\(").matcher(outbox); int checked = 0;
        while (removal.find())
        {
            String after = outbox.substring(removal.start(), Math.min(outbox.length(), removal.start() + 160));
            assertTrue("BUG-2: an outbox removal without a callback: " + after.split("\n")[0].trim(), after.contains("callback.accept("));
            checked++;
        }
        assertTrue("found the outbox removals", checked >= 3);
        assertEquals("entries are only cleared when the plugin is turned off (a logout keeps them, 2026-12-01)", 1, count(outbox, "entries.clear()"));
    }

    // ── What we tell members and reviewers matches the code ──────────────────
    @Test public void docsMatchTheSwitches() throws Exception
    {
        String readme = read("README.md");
        for (Method method : configItems())
        {
            ConfigItem item = method.getAnnotation(ConfigItem.class);
            if (!item.warning().isEmpty()) { assertTrue("README has a row for \"" + item.name() + "\"", readme.contains("| " + item.name() + " |")); }
        }
        String hub = read("docs/PLUGIN_HUB_PR.md");
        if (hub.contains("relays only typed messages"))
        { assertFalse("The Hub description says only typed messages are relayed, so clan broadcasts must start off", DEFAULTS.relayBroadcasts()); }
        assertTrue("the Hub warning= line keeps RuneLite's clause", Pattern.compile("(?m)^warning=.*" + Pattern.quote(WARNING_CLAUSE)).matcher(hub).find());
        assertTrue("the Hub PR keeps authors=cjlund9 (an organization repo needs it to update)", Pattern.compile("(?m)^authors=cjlund9$").matcher(hub).find());
        Matcher version = Pattern.compile("(?m)^version=(.+)$").matcher(read("runelite-plugin.properties"));
        assertTrue("runelite-plugin.properties has a version", version.find());
        assertEquals("runelite-plugin.properties and ApiClient.VERSION agree", com.ironcladrs.events.api.ApiClient.VERSION, version.group(1).trim());
    }

    private static int count(String text, String needle) { int n = 0, i = 0; while ((i = text.indexOf(needle, i)) >= 0) { n++; i += needle.length(); } return n; }
}
