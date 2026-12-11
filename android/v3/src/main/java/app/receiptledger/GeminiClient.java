package app.receiptledger;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

public final class GeminiClient {
    public static final String MODEL = "gemini-3.5-flash-lite";
    static final String ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/" + MODEL + ":generateContent";

    public static final String MSG_NETWORK = "沒有網絡，讀唔到收據。請檢查連線後再試，或者人手輸入。";
    public static final String MSG_BAD_KEY = "API 金鑰唔正確。請喺設定貼上有效金鑰後再試，或者人手輸入。";
    public static final String MSG_QUOTA = "已超出 API 用量限額。請遲啲再試，或者人手輸入。";
    public static final String MSG_MALFORMED = "讀取結果唔係有效嘅 JSON。請再試，或者人手輸入。";
    public static final String MSG_EMPTY = "收據上讀唔到資料。請再試，或者人手輸入。";
    public static final String MSG_FAILED = "讀取失敗。請再試，或者人手輸入。";

    public enum Kind {
        OK, EMPTY, MALFORMED, NETWORK, BAD_KEY, QUOTA, FAILED
    }

    public static final class Result {
        public final Kind kind;
        public final String message;
        public final JSONObject values;
        public final java.util.List<String> missing;

        Result(Kind kind, String message, JSONObject values, java.util.List<String> missing) {
            this.kind = kind;
            this.message = message;
            this.values = values == null ? new JSONObject() : values;
            this.missing = missing == null ? Collections.emptyList() : missing;
        }
    }

    private GeminiClient() {}

    public static JSONObject buildRequest(ReceiptSchema schema, String base64Jpeg) {
        try {
            JSONObject inline = new JSONObject();
            inline.put("mimeType", "image/jpeg");
            inline.put("data", base64Jpeg == null ? "" : base64Jpeg);
            JSONObject imagePart = new JSONObject();
            imagePart.put("inlineData", inline);
            JSONObject textPart = new JSONObject();
            textPart.put("text", schema.buildPrompt());
            JSONArray parts = new JSONArray();
            parts.put(textPart);
            parts.put(imagePart);
            JSONObject content = new JSONObject();
            content.put("role", "user");
            content.put("parts", parts);
            JSONArray contents = new JSONArray();
            contents.put(content);
            JSONObject generation = new JSONObject();
            generation.put("maxOutputTokens", 2048);
            generation.put("responseMimeType", "application/json");
            generation.put("responseJsonSchema", schema.responseSchema());
            JSONObject body = new JSONObject();
            body.put("contents", contents);
            body.put("generationConfig", generation);
            return body;
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    public static String extractText(String responseBody) {
        if (responseBody == null || responseBody.trim().isEmpty()) return "";
        try {
            return extractText(new JSONObject(responseBody));
        } catch (JSONException error) {
            return "";
        }
    }

    public static String extractText(JSONObject response) {
        JSONArray candidates = response.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) return "";
        JSONObject candidate = candidates.optJSONObject(0);
        if (candidate == null) return "";
        JSONObject content = candidate.optJSONObject("content");
        if (content == null) return "";
        JSONArray parts = content.optJSONArray("parts");
        if (parts == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part == null || part.optBoolean("thought", false)) continue;
            String text = part.optString("text", "");
            if (text.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(text);
        }
        return out.toString();
    }

    public static Kind classifyHttp(int code, String body) {
        String upper = body == null ? "" : body.toUpperCase(Locale.ROOT);
        if (code == 401 || code == 403
                || upper.contains("API_KEY_INVALID")
                || upper.contains("INVALID_API_KEY")
                || upper.contains("API KEY NOT VALID")
                || upper.contains("INCORRECT API KEY")) {
            return Kind.BAD_KEY;
        }
        if (code == 429 || code == 402
                || upper.contains("RESOURCE_EXHAUSTED")
                || upper.contains("QUOTA")
                || upper.contains("RATE LIMIT")
                || upper.contains("RATE_LIMIT")
                || upper.contains("INSUFFICIENT CREDITS")
                || upper.contains("PAYMENT REQUIRED")) {
            return Kind.QUOTA;
        }
        return Kind.FAILED;
    }

    public static Result read(String apiKey, String base64Jpeg, ReceiptSchema schema) {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty()) return failure(Kind.BAD_KEY, MSG_BAD_KEY);
        HttpsURLConnection connection = null;
        try {
            byte[] payload = buildRequest(schema, base64Jpeg).toString().getBytes(StandardCharsets.UTF_8);
            connection = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(60000);
            connection.setDoOutput(true);
            connection.setUseCaches(false);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("x-goog-api-key", key);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
            int code = connection.getResponseCode();
            String response = readStream(code >= 400 ? connection.getErrorStream() : connection.getInputStream());
            if (code >= 400) {
                Kind kind = classifyHttp(code, response);
                return failure(kind, messageFor(kind));
            }
            String text = extractText(response);
            if (text.trim().isEmpty()) return failure(Kind.FAILED, MSG_FAILED);
            ReceiptSchema.Projection projection = schema.project(text);
            if (projection.malformed) return failure(Kind.MALFORMED, MSG_MALFORMED);
            if (projection.empty) return failure(Kind.EMPTY, MSG_EMPTY);
            return new Result(Kind.OK, "", projection.values, projection.missing);
        } catch (UnknownHostException | ConnectException | SocketTimeoutException | NoRouteToHostException error) {
            return failure(Kind.NETWORK, MSG_NETWORK);
        } catch (IOException error) {
            String detail = error.getMessage() == null ? "" : error.getMessage().toLowerCase(Locale.ROOT);
            if (detail.contains("network") || detail.contains("host") || detail.contains("connect")
                    || detail.contains("timeout") || detail.contains("unreachable")) {
                return failure(Kind.NETWORK, MSG_NETWORK);
            }
            return failure(Kind.FAILED, MSG_FAILED);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static Result failure(Kind kind, String message) {
        return new Result(kind, message, new JSONObject(), Collections.emptyList());
    }

    private static String messageFor(Kind kind) {
        return switch (kind) {
            case NETWORK -> MSG_NETWORK;
            case BAD_KEY -> MSG_BAD_KEY;
            case QUOTA -> MSG_QUOTA;
            case MALFORMED -> MSG_MALFORMED;
            case EMPTY -> MSG_EMPTY;
            default -> MSG_FAILED;
        };
    }

    private static String readStream(InputStream input) throws IOException {
        if (input == null) return "";
        try (InputStream in = input) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int n;
            int cap = 256 * 1024;
            while ((n = in.read(tmp)) >= 0 && buf.size() < cap) {
                int allowed = Math.min(n, cap - buf.size());
                buf.write(tmp, 0, allowed);
            }
            return buf.toString(StandardCharsets.UTF_8);
        }
    }
}
