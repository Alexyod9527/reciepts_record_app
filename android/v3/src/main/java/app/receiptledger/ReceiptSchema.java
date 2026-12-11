package app.receiptledger;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Receipt columns live in the schema file. The selected reader is asked for
 * those keys, and the page fills each form control by matching the key to its label.
 */
public final class ReceiptSchema {
    public static final class Field {
        public final String key;
        public final String description;
        public final String kind;

        Field(String key, String description, String kind) {
            this.key = key;
            this.description = description == null ? "" : description;
            this.kind = kind == null || kind.isEmpty() ? "text" : kind;
        }
    }

    public static final class Projection {
        public final boolean malformed;
        public final boolean empty;
        public final JSONObject values;
        public final List<String> missing;

        Projection(boolean malformed, boolean empty, JSONObject values, List<String> missing) {
            this.malformed = malformed;
            this.empty = empty;
            this.values = values == null ? new JSONObject() : values;
            this.missing = missing == null ? Collections.emptyList() : missing;
        }
    }

    private final String raw;
    private final JSONObject root;
    private final List<Field> fields;

    private ReceiptSchema(String raw, JSONObject root, List<Field> fields) {
        this.raw = raw;
        this.root = root;
        this.fields = fields;
    }

    public static ReceiptSchema load(String json) {
        try {
            JSONObject root = new JSONObject(new JSONTokener(json));
            JSONObject properties = root.getJSONObject("properties");
            JSONArray order = root.optJSONArray("x-fieldOrder");
            List<Field> fields = new ArrayList<>();
            if (order != null) {
                for (int i = 0; i < order.length(); i++) {
                    String key = order.getString(i);
                    fields.add(readField(key, properties.getJSONObject(key)));
                }
            }
            if (fields.isEmpty()) {
                throw new IllegalArgumentException("schema 沒有欄位");
            }
            return new ReceiptSchema(json, root, Collections.unmodifiableList(fields));
        } catch (IllegalArgumentException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalArgumentException("欄位 schema 讀唔到");
        }
    }

    private static Field readField(String key, JSONObject property) {
        return new Field(key, property.optString("description", ""), property.optString("x-kind", "text"));
    }

    public List<Field> fields() {
        return fields;
    }

    public List<String> keys() {
        List<String> keys = new ArrayList<>();
        for (Field field : fields) keys.add(field.key);
        return keys;
    }

    public String rawJson() {
        return raw;
    }

    public String buildPrompt() {
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) names.append("、");
            names.append(fields.get(i).key);
        }
        return "你負責讀取這張收據相片，只回傳一個 JSON 物件。\n"
                + "不要加解釋，不要加 markdown。\n"
                + "JSON 的 key 必須同下面 schema 入面 properties 的名稱完全一樣，順序係："
                + names
                + "。\n"
                + "不要用英文 key，不要輸出 x-kind 或 x-fieldOrder。\n"
                + "睇唔到、劃掉、或者表格沒有的欄位用空字串。\n"
                + "費用只填數字，不要貨幣符號或「蚊」。時間用 24 小時制 HH:MM。日期用 YYYY-MM-DD。\n"
                + "以下係欄位 schema 同每個欄位的說明：\n"
                + raw;
    }

    public JSONObject responseSchema() {
        try {
            JSONObject schema = new JSONObject();
            schema.put("type", "object");
            String description = root.optString("description", "");
            if (!description.isEmpty()) schema.put("description", description);
            schema.put("additionalProperties", false);
            JSONArray order = new JSONArray();
            JSONArray required = new JSONArray();
            JSONObject properties = new JSONObject();
            for (Field field : fields) {
                order.put(field.key);
                required.put(field.key);
                JSONObject property = new JSONObject();
                property.put("type", "string");
                property.put("description", field.description);
                properties.put(field.key, property);
            }
            schema.put("propertyOrdering", order);
            schema.put("required", required);
            schema.put("properties", properties);
            return schema;
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    /** Same fields as {@link #responseSchema()} without Gemini-only keywords. */
    public JSONObject openAiSchema() {
        JSONObject schema = responseSchema();
        schema.remove("propertyOrdering");
        return schema;
    }

    public Projection project(String modelText) {
        JSONObject parsed = parseModelObject(modelText);
        if (parsed == null) {
            return new Projection(true, true, new JSONObject(), keys());
        }
        try {
            JSONObject values = new JSONObject();
            List<String> missing = new ArrayList<>();
            boolean any = false;
            for (Field field : fields) {
                String value = "";
                if (parsed.has(field.key) && !parsed.isNull(field.key)) {
                    value = sanitize(field, parsed.get(field.key));
                }
                values.put(field.key, value);
                if (value.isEmpty()) missing.add(field.key);
                else any = true;
            }
            return new Projection(false, !any, values, missing);
        } catch (JSONException error) {
            return new Projection(true, true, new JSONObject(), keys());
        }
    }

    public static JSONObject parseModelObject(String text) {
        if (text == null) return null;
        String trimmed = stripFence(text.trim());
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start >= 0 && end > start) trimmed = trimmed.substring(start, end + 1);
        try {
            Object value = new JSONTokener(trimmed).nextValue();
            if (value instanceof JSONObject) return (JSONObject) value;
            if (value instanceof JSONArray array && array.length() == 1) {
                JSONObject object = array.optJSONObject(0);
                if (object != null) return object;
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static String stripFence(String text) {
        if (!text.startsWith("```")) return text;
        int firstBreak = text.indexOf('\n');
        String body = firstBreak >= 0 ? text.substring(firstBreak + 1) : text;
        int fence = body.lastIndexOf("```");
        if (fence >= 0) body = body.substring(0, fence);
        return body.trim();
    }

    static String sanitize(Field field, Object raw) {
        String text = stringify(raw);
        return switch (field.kind) {
            case "date" -> normalizeDate(text);
            case "time" -> normalizeTime(text);
            case "money" -> normalizeMoney(text);
            default -> cleanText(text);
        };
    }

    private static String stringify(Object raw) {
        if (raw == null || raw == JSONObject.NULL) return "";
        if (raw instanceof Number number) {
            double value = number.doubleValue();
            if (!Double.isFinite(value)) return "";
            if (value == Math.rint(value) && Math.abs(value) < Long.MAX_VALUE) {
                return String.valueOf((long) value);
            }
            return String.valueOf(value);
        }
        return String.valueOf(raw).trim();
    }

    static String normalizeDate(String raw) {
        String text = normalizeWidth(raw).trim();
        if (text.isEmpty()) return "";
        Matcher boxes = Pattern.compile("日\\s*(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*年\\s*(20\\d{2})").matcher(text);
        if (boxes.find()) {
            String formatted = setDate(boxes.group(3), boxes.group(2), boxes.group(1));
            if (formatted != null) return formatted;
        }
        Matcher iso = Pattern.compile("(20\\d{2})\\s*[-/.年]\\s*(\\d{1,2})\\s*[-/.月]\\s*(\\d{1,2})").matcher(text);
        if (iso.find()) {
            String formatted = setDate(iso.group(1), iso.group(2), iso.group(3));
            if (formatted != null) return formatted;
        }
        return "";
    }

    private static String setDate(String year, String monthText, String dayText) {
        int month = Integer.parseInt(monthText);
        int day = Integer.parseInt(dayText);
        if (month < 1 || month > 12 || day < 1 || day > 31) return null;
        return String.format(Locale.US, "%s-%02d-%02d", year, month, day);
    }

    static String normalizeTime(String raw) {
        String text = normalizeWidth(raw).trim();
        var clock = java.util.regex.Pattern.compile("(\\d{1,2})\\s*[:.]\\s*(\\d{2})").matcher(text);
        if (clock.find()) {
            String formatted = clock(clock.group(1), clock.group(2));
            if (!formatted.isEmpty()) return formatted;
        }
        var compact = java.util.regex.Pattern.compile("(?<!\\d)(\\d{3,4})(?!\\d)").matcher(text);
        if (compact.find()) {
            String digits = compact.group(1);
            String padded = digits.length() == 3 ? "0" + digits : digits;
            if (padded.length() == 4) {
                String formatted = clock(padded.substring(0, 2), padded.substring(2));
                if (!formatted.isEmpty()) return formatted;
            }
        }
        return "";
    }

    private static String clock(String hourText, String minuteText) {
        int hour = Integer.parseInt(hourText);
        int minute = Integer.parseInt(minuteText);
        if (hour > 23 || minute > 59) return "";
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    static String normalizeMoney(String raw) {
        String text = normalizeWidth(raw).replace(",", "").replace("，", "");
        var matcher = java.util.regex.Pattern.compile("(\\d{1,6}(?:\\.\\d{1,2})?)").matcher(text);
        while (matcher.find()) {
            String number = matcher.group(1);
            if (number.matches("20\\d{2}")) continue;
            double value = Double.parseDouble(number);
            if (value <= 0 || value > 100000) continue;
            if (number.contains(".")) {
                number = number.replaceAll("0+$", "").replaceAll("\\.$", "");
            }
            return number;
        }
        return "";
    }

    private static String cleanText(String raw) {
        String text = raw.replaceAll("[\\u0000-\\u001F]+", " ").replaceAll("\\s+", " ").trim();
        if (text.length() > 120) text = text.substring(0, 120).trim();
        return text;
    }

    private static String normalizeWidth(String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '０' && c <= '９') out.append((char) ('0' + (c - '０')));
            else if (c == '：') out.append(':');
            else out.append(c);
        }
        return out.toString();
    }
}
