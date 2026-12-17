package app.receiptledger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LedgerV3Test {
    private static final List<String> COLUMNS = List.of(
            "日期", "開始時間", "結束時間", "上貨點", "落貨點", "備註",
            "車費", "隧道費", "停車場費", "其他費用", "總收費"
    );

    @Test
    public void schemaUsesLedgerColumnsInOrder() throws Exception {
        ReceiptSchema schema = load();
        assertEquals(COLUMNS, schema.keys());
        String raw = schema.rawJson().toLowerCase();
        assertFalse(raw.contains("vendor"));
        assertFalse(raw.contains("gogo"));
        assertFalse(raw.contains("aiza"));
        JSONObject response = schema.responseSchema();
        assertEquals("object", response.getString("type"));
        assertFalse(response.has("x-kind"));
        assertFalse(response.getJSONObject("properties").getJSONObject("日期").has("x-kind"));
        List<String> responseKeys = new ArrayList<>();
        Iterator<String> names = response.getJSONObject("properties").keys();
        while (names.hasNext()) responseKeys.add(names.next());
        List<String> expected = new ArrayList<>(COLUMNS);
        List<String> actual = new ArrayList<>(responseKeys);
        java.util.Collections.sort(expected);
        java.util.Collections.sort(actual);
        assertEquals(expected, actual);
        JSONArray order = response.getJSONArray("propertyOrdering");
        for (int i = 0; i < COLUMNS.size(); i++) {
            assertEquals(COLUMNS.get(i), order.getString(i));
            assertTrue(response.getJSONObject("properties").getJSONObject(COLUMNS.get(i)).getString("description").length() > 8);
        }
    }

    @Test
    public void promptContainsSchemaKeysAndDescriptions() throws Exception {
        ReceiptSchema schema = load();
        String prompt = schema.buildPrompt();
        for (String column : COLUMNS) assertTrue(prompt.contains(column));
        assertTrue(prompt.contains("格式 YYYY-MM-DD"));
        assertTrue(prompt.contains("日 2 月 10 年 2026"));
        assertTrue(prompt.contains("2026-10-02"));
        assertTrue(prompt.contains("不要寫成 2026-02-10"));
        assertTrue(prompt.contains("上貨地點"));
        assertTrue(prompt.contains("落貨地點"));
        assertTrue(prompt.contains("收據上的備註"));
        assertTrue(prompt.contains("對應表格欄位「車費」"));
        assertTrue(prompt.contains("對應表格欄位「隧道費」"));
        assertTrue(prompt.contains("對應表格欄位「停車場費」"));
        assertTrue(prompt.contains("對應表格欄位「其他費用」"));
        assertTrue(prompt.contains("用來核對"));
        assertTrue(prompt.contains("schema"));
        assertFalse(prompt.toLowerCase().contains("aiza"));
    }

    @Test
    public void projectsGeminiJsonByColumnName() throws Exception {
        ReceiptSchema schema = load();
        String body = """
                {"candidates":[{"content":{"parts":[
                  {"thought":true,"text":"skip"},
                  {"text":"```json\\n{\\"日期\\":\\"2026年12月11日\\",\\"開始時間\\":\\"13：30\\",\\"結束時間\\":\\"1520\\",\\"上貨點\\":\\"新蒲崗\\",\\"落貨點\\":\\"沙田\\",\\"車費\\":550,\\"停車場費\\":\\"$41蚊\\",\\"總收費\\":\\"591\\"}\\n```"}
                ]}}]}
                """;
        String text = GeminiClient.extractText(body);
        ReceiptSchema.Projection projection = schema.project(text);
        assertFalse(projection.malformed);
        assertFalse(projection.empty);
        assertEquals("2026-12-11", projection.values.getString("日期"));
        assertEquals("13:30", projection.values.getString("開始時間"));
        assertEquals("15:20", projection.values.getString("結束時間"));
        assertEquals("新蒲崗", projection.values.getString("上貨點"));
        assertEquals("沙田", projection.values.getString("落貨點"));
        assertEquals("", projection.values.getString("備註"));
        assertEquals("550", projection.values.getString("車費"));
        assertEquals("", projection.values.getString("隧道費"));
        assertEquals("41", projection.values.getString("停車場費"));
        assertEquals("", projection.values.getString("其他費用"));
        assertEquals("591", projection.values.getString("總收費"));
        assertTrue(projection.missing.contains("備註"));
        assertTrue(projection.missing.contains("隧道費"));
        assertFalse(projection.missing.contains("日期"));
    }

    @Test
    public void receiptDayMonthBoxesStayInDayMonthOrder() throws Exception {
        ReceiptSchema schema = load();
        ReceiptSchema.Projection projection = schema.project("{\"日期\":\"日 2 月 10 年 2026\"}");
        assertFalse(projection.malformed);
        assertEquals("2026-10-02", projection.values.getString("日期"));
        assertFalse("2026-02-10".equals(projection.values.getString("日期")));
    }

    @Test
    public void malformedAndEmptyJsonAreReported() throws Exception {
        ReceiptSchema schema = load();
        ReceiptSchema.Projection broken = schema.project("這不是 JSON");
        assertTrue(broken.malformed);
        ReceiptSchema.Projection empty = schema.project("{\"日期\":\"\",\"開始時間\":\"\"}");
        assertFalse(empty.malformed);
        assertTrue(empty.empty);
        assertEquals(COLUMNS.size(), empty.missing.size());
    }

    @Test
    public void httpErrorsMapToChineseCases() {
        assertEquals(GeminiClient.Kind.BAD_KEY, GeminiClient.classifyHttp(400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}"));
        assertEquals(GeminiClient.Kind.BAD_KEY, GeminiClient.classifyHttp(401, "API key not valid"));
        assertEquals(GeminiClient.Kind.QUOTA, GeminiClient.classifyHttp(429, "{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\"}}"));
        assertEquals(GeminiClient.Kind.FAILED, GeminiClient.classifyHttp(500, "unavailable"));
        assertEquals(GeminiClient.Kind.BAD_KEY, GeminiClient.classifyHttp(401, "{\"error\":{\"code\":\"invalid_api_key\"}}"));
        assertEquals(GeminiClient.Kind.QUOTA, GeminiClient.classifyHttp(402, "insufficient credits"));
        assertEquals(GeminiClient.Kind.QUOTA, GeminiClient.classifyHttp(429, "rate_limit_exceeded"));
        assertEquals(GeminiClient.MODEL, "gemini-3.5-flash-lite");
    }

    @Test
    public void requestCarriesSchemaAndNotAnApiKey() throws Exception {
        ReceiptSchema schema = load();
        JSONObject body = GeminiClient.buildRequest(schema, "abc");
        String raw = body.toString();
        assertFalse(raw.contains("AIza"));
        assertFalse(raw.toLowerCase().contains("x-goog-api-key"));
        assertEquals("application/json", body.getJSONObject("generationConfig").getString("responseMimeType"));
        assertEquals("abc", body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(1).getJSONObject("inlineData").getString("data"));
        assertEquals("日期", body.getJSONObject("generationConfig").getJSONObject("responseJsonSchema").getJSONArray("propertyOrdering").getString(0));
        assertTrue(body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text").contains("總收費"));
    }

    @Test
    public void geminiStaysDefaultAndHkustUsesTheThreeSliderModels() throws Exception {
        ReceiptSchema schema = load();
        assertEquals(VisionClient.PROVIDER_GEMINI, VisionClient.normalize(null));
        assertEquals(VisionClient.PROVIDER_GEMINI, VisionClient.normalize("something-else"));
        assertEquals(VisionClient.PROVIDER_GEMINI, VisionClient.normalize("groq"));
        assertEquals(VisionClient.PROVIDER_GEMINI, VisionClient.normalize("OpenRouter"));
        assertTrue(VisionClient.isRemovedProvider("groq"));
        assertTrue(VisionClient.isRemovedProvider(" openrouter "));
        assertFalse(VisionClient.isRemovedProvider("hkust"));
        assertEquals(VisionClient.PROVIDER_XAI, VisionClient.normalize("Grok"));
        assertEquals(VisionClient.PROVIDER_HKUST, VisionClient.normalize("HKUST"));
        assertEquals("Gemini", VisionClient.label("groq"));
        assertEquals("Grok（xAI）", VisionClient.label("xai"));
        assertEquals("HKUST Generative AI", VisionClient.label("hkust"));
        assertEquals(GeminiClient.MODEL, VisionClient.modelFor("gemini", "ignored"));
        assertEquals(GeminiClient.MODEL, VisionClient.modelFor("openrouter", "gpt-4o"));
        assertEquals("grok-4.7", VisionClient.XAI_MODEL);
        assertEquals(List.of("gemini-2.5-flash", "gpt-4o", "qwen/qwen3.8-max"), VisionClient.HKUST_MODELS);
        assertEquals("gemini-2.5-flash", VisionClient.HKUST_DEFAULT_MODEL);
        assertEquals("gemini-2.5-flash", VisionClient.hkustModel(null));
        assertEquals("gemini-2.5-flash", VisionClient.hkustModel("gpt-o4"));
        assertEquals("gpt-4o", VisionClient.hkustModel("gpt-4o"));
        assertEquals("qwen/qwen3.8-max", VisionClient.hkustModel("qwen/qwen3.8-max"));
        assertEquals(0, VisionClient.hkustModelIndex("missing"));
        assertEquals(1, VisionClient.hkustModelIndex("gpt-4o"));
        assertEquals(2, VisionClient.hkustModelIndex("qwen/qwen3.8-max"));
        assertEquals("api-key", VisionClient.authorizationHeader("hkust"));
        assertEquals("device-key-123456", VisionClient.authorizationValue("hkust", " device-key-123456 "));
        assertEquals("Authorization", VisionClient.authorizationHeader("xai"));
        assertEquals("Bearer device-key-123456", VisionClient.authorizationValue("xai", "device-key-123456"));
        assertEquals(VisionClient.HKUST_ENDPOINT, VisionClient.endpoint("hkust"));
        assertEquals(VisionClient.XAI_ENDPOINT, VisionClient.endpoint("grok"));
        assertEquals(null, VisionClient.endpoint("groq"));
        assertEquals(null, VisionClient.endpoint("openrouter"));
        assertFalse(VisionClient.acceptableApiKey("short"));
        assertFalse(VisionClient.acceptableApiKey("has a space inside"));
        assertTrue(VisionClient.storableApiKey(""));
        assertTrue(VisionClient.acceptableApiKey("device-key-123456"));

        JSONObject xai = VisionClient.buildChatRequest("xai", null, "abc", schema);
        assertEquals(VisionClient.XAI_MODEL, xai.getString("model"));
        assertEquals("low", xai.getString("reasoning_effort"));
        assertFalse(xai.has("provider"));
        assertChatCarriesSchema(xai);

        JSONObject hkustDefault = VisionClient.buildChatRequest("hkust", null, "abc", schema);
        assertEquals("gemini-2.5-flash", hkustDefault.getString("model"));
        assertEquals(4096, hkustDefault.getInt("max_tokens"));
        assertFalse(hkustDefault.has("provider"));
        assertFalse(hkustDefault.has("reasoning_effort"));
        assertChatCarriesSchema(hkustDefault);
        JSONObject gpt = VisionClient.buildChatRequest("hkust", "gpt-4o", "abc", schema);
        assertEquals("gpt-4o", gpt.getString("model"));
        assertChatCarriesSchema(gpt);
        JSONObject qwen = VisionClient.buildChatRequest("hkust", "qwen/qwen3.8-max", "abc", schema);
        assertEquals("qwen/qwen3.8-max", qwen.getString("model"));
        assertChatCarriesSchema(qwen);
        JSONObject typo = VisionClient.buildChatRequest("hkust", "gpt-o4", "abc", schema);
        assertEquals("gemini-2.5-flash", typo.getString("model"));
        JSONObject removed = VisionClient.buildChatRequest("groq", "gpt-4o", "abc", schema);
        assertEquals(GeminiClient.MODEL, removed.getString("model"));
        assertFalse(removed.has("provider"));

        String raw = xai.toString() + hkustDefault.toString() + gpt.toString() + qwen.toString();
        assertFalse(raw.contains("device-key-123456"));
        assertFalse(raw.toLowerCase().contains("authorization"));
        assertFalse(raw.toLowerCase().contains("api-key"));
        assertFalse(raw.toLowerCase().contains("groq"));
        assertFalse(raw.toLowerCase().contains("openrouter"));
        assertFalse(raw.toLowerCase().contains("gogo"));

        String text = VisionClient.extractChatText("""
                {"choices":[{"message":{"content":"{\\"日期\\":\\"2026-10-02\\",\\"上貨點\\":\\"觀塘\\"}"}}]}
                """);
        ReceiptSchema.Projection projection = schema.project(text);
        assertEquals("2026-10-02", projection.values.getString("日期"));
        assertEquals("觀塘", projection.values.getString("上貨點"));
        GeminiClient.Result missing = VisionClient.read("hkust", "", "gpt-4o", "abc", schema);
        assertEquals(GeminiClient.Kind.BAD_KEY, missing.kind);
        GeminiClient.Result shortKey = VisionClient.read("hkust", "short", "not-a-choice", "abc", schema);
        assertEquals(GeminiClient.Kind.BAD_KEY, shortKey.kind);
        GeminiClient.Result removedKey = VisionClient.read("groq", "", null, "abc", schema);
        assertEquals(GeminiClient.Kind.BAD_KEY, removedKey.kind);
        GeminiClient.Result removedRouter = VisionClient.read("openrouter", "   ", "not a model", "abc", schema);
        assertEquals(GeminiClient.Kind.BAD_KEY, removedRouter.kind);
    }

    @Test
    public void pageStartsOnPdfAndKeepsSettingsInTheDrawer() throws Exception {
        String html = new String(Files.readAllBytes(page("src/main/assets/receipt-ledger.html")), StandardCharsets.UTF_8);
        int select = html.indexOf("id=\"exportFormat\"");
        int end = html.indexOf("</select>", select);
        String block = html.substring(select, end);
        assertTrue(block.indexOf("value=\"pdf\"") >= 0);
        assertTrue(block.indexOf("value=\"pdf\"") < block.indexOf("value=\"xlsx\""));
        assertTrue(block.contains("selected"));
        int main = html.indexOf("<main>");
        int mainEnd = html.indexOf("</main>", main);
        String drawer = html.substring(0, main);
        String screen = html.substring(main, mainEnd);
        assertTrue(drawer.contains("id=\"sideDrawer\""));
        assertTrue(drawer.contains("使用說明"));
        assertTrue(drawer.contains("id=\"helpToggle\""));
        assertTrue(drawer.contains("id=\"settingsHeading\""));
        assertTrue(drawer.contains("id=\"helpPanel\""));
        assertTrue(drawer.contains("id=\"repoLink\""));
        assertTrue(html.contains("<title>運輸記錄</title>"));
        assertTrue(html.contains("<h1>運輸記錄</h1>"));
        assertTrue(html.contains("sheet name=\"運輸記錄\""));
        assertTrue(html.contains("讀取緊收據，請稍等"));
        assertFalse(html.contains("收據記帳"));
        assertTrue(html.contains("var STORAGE_KEY = \"receipt-ledger-v1\""));
        assertTrue(drawer.contains("href=\"https://github.com/Alexyod9527/reciepts_record_app\""));
        assertTrue(drawer.contains("GitHub：下載最新版本同說明"));
        assertTrue(MainActivity.opensExternally("https://github.com/Alexyod9527/reciepts_record_app"));
        assertTrue(MainActivity.opensExternally("https://github.com/Alexyod9527/reciepts_record_app/"));
        assertFalse(MainActivity.opensExternally("https://github.com/Alexyod9527/reciepts_record_app/issues"));
        assertFalse(MainActivity.opensExternally("https://receipt-ledger.app/index.html"));
        assertFalse(MainActivity.opensExternally("javascript:alert(1)"));
        assertTrue(drawer.contains("id=\"settingsPanel\""));
        assertTrue(drawer.contains("id=\"apiKey\""));
        assertFalse(drawer.contains("id=\"keyGemini\""));
        assertFalse(drawer.contains("id=\"keyXai\""));
        assertFalse(drawer.contains("id=\"keyHkust\""));
        assertTrue(html.contains("id=\"readPopup\""));
        assertTrue(drawer.contains("id=\"providerSelect\""));
        assertTrue(drawer.contains("value=\"hkust\""));
        assertTrue(drawer.contains("HKUST Generative AI"));
        assertTrue(drawer.contains("id=\"hkustModel\""));
        assertFalse(drawer.contains("type=\"range\""));
        assertFalse(html.contains("滑桿"));
        int modelSelect = drawer.indexOf("id=\"hkustModel\"");
        int modelEnd = drawer.indexOf("</select>", modelSelect);
        String modelBlock = drawer.substring(modelSelect, modelEnd);
        assertTrue(modelBlock.contains("value=\"gemini-2.5-flash\" selected"));
        assertTrue(modelBlock.indexOf("value=\"gemini-2.5-flash\"") < modelBlock.indexOf("value=\"gpt-4o\""));
        assertTrue(modelBlock.indexOf("value=\"gpt-4o\"") < modelBlock.indexOf("value=\"qwen/qwen3.8-max\""));
        for (String model : VisionClient.HKUST_MODELS) assertTrue(modelBlock.contains("value=\"" + model + "\""));
        assertTrue(html.contains(VisionClient.XAI_MODEL));
        assertFalse(html.toLowerCase().contains("groq"));
        assertFalse(html.toLowerCase().contains("openrouter"));
        assertFalse(html.contains("gpt-o4"));
        assertTrue(screen.contains(">PDF<"));
        assertFalse(screen.contains("使用說明"));
        assertFalse(screen.contains("API 金鑰"));
        assertFalse(html.toLowerCase().contains("gogo"));
        String bootstrap = new String(Files.readAllBytes(page("src/main/assets/gemini-bootstrap.js")), StandardCharsets.UTF_8);
        assertTrue(bootstrap.contains("openSideDrawer"));
        assertTrue(bootstrap.contains("readPopup"));
        assertFalse(bootstrap.contains("keySettings"));
        assertFalse(bootstrap.toLowerCase().contains("gogo"));
        assertFalse(bootstrap.contains("AIza"));
    }

    private static void assertChatCarriesSchema(JSONObject body) throws Exception {
        assertEquals("json_schema", body.getJSONObject("response_format").getString("type"));
        JSONObject schema = body.getJSONObject("response_format").getJSONObject("json_schema");
        assertEquals("receipt_fields", schema.getString("name"));
        assertTrue(schema.getBoolean("strict"));
        assertEquals("日期", schema.getJSONObject("schema").getJSONArray("required").getString(0));
        assertFalse(schema.getJSONObject("schema").has("propertyOrdering"));
        JSONArray content = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content");
        assertEquals("text", content.getJSONObject(0).getString("type"));
        assertTrue(content.getJSONObject(0).getString("text").contains("總收費"));
        assertEquals("data:image/jpeg;base64,abc", content.getJSONObject(1).getJSONObject("image_url").getString("url"));
    }

    private static Path page(String relative) {
        Path direct = Path.of(relative);
        if (Files.exists(direct)) return direct;
        return Path.of("android", "v3", relative);
    }

    private static ReceiptSchema load() throws Exception {
        Path path = Path.of("schema", "receipt-fields.json");
        if (!Files.exists(path)) path = Path.of("android", "v3", "schema", "receipt-fields.json");
        return ReceiptSchema.load(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }
}
