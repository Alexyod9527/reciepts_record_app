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

    private static ReceiptSchema load() throws Exception {
        Path path = Path.of("schema", "receipt-fields.json");
        if (!Files.exists(path)) path = Path.of("android", "v3", "schema", "receipt-fields.json");
        return ReceiptSchema.load(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }
}
