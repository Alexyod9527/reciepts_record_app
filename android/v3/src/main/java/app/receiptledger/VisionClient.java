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
import java.util.List;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

/**
 * Reads a receipt photo through the provider the user picked.
 * Gemini stays the default. API keys are passed in by the caller and are
 * never written into the request body.
 */
public final class VisionClient {
    public static final String PROVIDER_GEMINI = "gemini";
    public static final String PROVIDER_XAI = "xai";
    public static final String PROVIDER_HKUST = "hkust";

    /** Vision model from the xAI model list: text and image in, structured outputs. */
    public static final String XAI_MODEL = "grok-4.7";
    /**
     * Models the HKUST Generative AI gateway accepted for this receipt.
     * The first entry is the default: it read the sample handwritten receipt best.
     */
    public static final List<String> HKUST_MODELS = List.of(
            "gemini-2.5-flash",
            "gpt-4o",
            "qwen/qwen3.8-max"
    );
    public static final String HKUST_DEFAULT_MODEL = HKUST_MODELS.get(0);
    /** Header name required by the HKUST gateway. It is not Authorization. */
    public static final String HKUST_AUTH_HEADER = "api-key";

    static final String XAI_ENDPOINT = "https://api.x.ai/v1/chat/completions";
    static final String HKUST_ENDPOINT = "https://hkust.azure-api.net/hkust-genai/v1/chat/completions";

    private VisionClient() {}

    public static boolean isRemovedProvider(String provider) {
        if (provider == null) return false;
        return switch (provider.trim().toLowerCase(Locale.ROOT)) {
            case "groq", "openrouter" -> true;
            default -> false;
        };
    }

    public static String normalize(String provider) {
        if (provider == null || isRemovedProvider(provider)) return PROVIDER_GEMINI;
        return switch (provider.trim().toLowerCase(Locale.ROOT)) {
            case PROVIDER_XAI, "grok" -> PROVIDER_XAI;
            case PROVIDER_HKUST, "hkust-genai" -> PROVIDER_HKUST;
            default -> PROVIDER_GEMINI;
        };
    }

    public static String label(String provider) {
        return switch (normalize(provider)) {
            case PROVIDER_XAI -> "Grok（xAI）";
            case PROVIDER_HKUST -> "HKUST Generative AI";
            default -> "Gemini";
        };
    }

    public static String hkustModel(String requested) {
        String model = requested == null ? "" : requested.trim();
        for (String allowed : HKUST_MODELS) {
            if (allowed.equals(model)) return allowed;
        }
        return HKUST_DEFAULT_MODEL;
    }

    public static int hkustModelIndex(String requested) {
        String model = hkustModel(requested);
        for (int i = 0; i < HKUST_MODELS.size(); i++) {
            if (HKUST_MODELS.get(i).equals(model)) return i;
        }
        return 0;
    }

    public static String modelFor(String provider, String requested) {
        return switch (normalize(provider)) {
            case PROVIDER_XAI -> XAI_MODEL;
            case PROVIDER_HKUST -> hkustModel(requested);
            default -> GeminiClient.MODEL;
        };
    }

    public static String authorizationHeader(String provider) {
        return PROVIDER_HKUST.equals(normalize(provider)) ? HKUST_AUTH_HEADER : "Authorization";
    }

    public static String authorizationValue(String provider, String apiKey) {
        String key = apiKey == null ? "" : apiKey.trim();
        if (PROVIDER_HKUST.equals(normalize(provider))) return key;
        return "Bearer " + key;
    }

    public static boolean acceptableApiKey(String key) {
        String trimmed = key == null ? "" : key.trim();
        if (trimmed.length() < 10 || trimmed.length() > 400) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c <= 0x20 || c == 0x7f) return false;
        }
        return true;
    }

    public static boolean storableApiKey(String key) {
        String trimmed = key == null ? "" : key.trim();
        return trimmed.isEmpty() || acceptableApiKey(trimmed);
    }

    public static JSONObject buildChatRequest(String provider, String model, String base64Jpeg, ReceiptSchema schema) {
        try {
            String id = normalize(provider);
            JSONObject textPart = new JSONObject();
            textPart.put("type", "text");
            textPart.put("text", schema.buildPrompt());
            JSONObject imageUrl = new JSONObject();
            imageUrl.put("url", "data:image/jpeg;base64," + (base64Jpeg == null ? "" : base64Jpeg));
            JSONObject imagePart = new JSONObject();
            imagePart.put("type", "image_url");
            imagePart.put("image_url", imageUrl);
            JSONArray content = new JSONArray();
            content.put(textPart);
            content.put(imagePart);
            JSONObject message = new JSONObject();
            message.put("role", "user");
            message.put("content", content);
            JSONArray messages = new JSONArray();
            messages.put(message);

            JSONObject jsonSchema = new JSONObject();
            jsonSchema.put("name", "receipt_fields");
            jsonSchema.put("strict", true);
            jsonSchema.put("schema", schema.openAiSchema());
            JSONObject responseFormat = new JSONObject();
            responseFormat.put("type", "json_schema");
            responseFormat.put("json_schema", jsonSchema);

            JSONObject body = new JSONObject();
            body.put("model", modelFor(id, model));
            body.put("messages", messages);
            body.put("response_format", responseFormat);
            if (PROVIDER_XAI.equals(id)) {
                body.put("reasoning_effort", "low");
                body.put("max_tokens", 4096);
            } else if (PROVIDER_HKUST.equals(id)) {
                body.put("max_tokens", 4096);
            }
            return body;
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    public static String extractChatText(String responseBody) {
        if (responseBody == null || responseBody.trim().isEmpty()) return "";
        try {
            return extractChatText(new JSONObject(responseBody));
        } catch (JSONException error) {
            return "";
        }
    }

    public static String extractChatText(JSONObject response) {
        JSONArray choices = response.optJSONArray("choices");
        if (choices == null || choices.length() == 0) return "";
        JSONObject choice = choices.optJSONObject(0);
        if (choice == null) return "";
        JSONObject message = choice.optJSONObject("message");
        if (message == null) return "";
        Object content = message.opt("content");
        if (content instanceof String text) return text;
        if (content instanceof JSONArray parts) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part == null) continue;
                String text = part.optString("text", "");
                if (text.isEmpty()) continue;
                if (out.length() > 0) out.append('\n');
                out.append(text);
            }
            return out.toString();
        }
        return "";
    }

    public static GeminiClient.Result read(String provider, String apiKey, String model, String base64Jpeg, ReceiptSchema schema) {
        String id = normalize(provider);
        if (PROVIDER_GEMINI.equals(id)) return GeminiClient.read(apiKey, base64Jpeg, schema);
        String key = apiKey == null ? "" : apiKey.trim();
        if (!acceptableApiKey(key)) return failure(GeminiClient.Kind.BAD_KEY, GeminiClient.MSG_BAD_KEY);
        String url = endpoint(id);
        if (url == null) return failure(GeminiClient.Kind.FAILED, GeminiClient.MSG_FAILED);
        HttpsURLConnection connection = null;
        try {
            byte[] payload = buildChatRequest(id, modelFor(id, model), base64Jpeg, schema)
                    .toString()
                    .getBytes(StandardCharsets.UTF_8);
            connection = (HttpsURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(60000);
            connection.setDoOutput(true);
            connection.setUseCaches(false);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty(authorizationHeader(id), authorizationValue(id, key));
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
            int code = connection.getResponseCode();
            String response = readStream(code >= 400 ? connection.getErrorStream() : connection.getInputStream());
            if (code >= 400) {
                GeminiClient.Kind kind = GeminiClient.classifyHttp(code, response);
                return failure(kind, messageFor(kind));
            }
            String text = extractChatText(response);
            if (text.trim().isEmpty()) return failure(GeminiClient.Kind.FAILED, GeminiClient.MSG_FAILED);
            ReceiptSchema.Projection projection = schema.project(text);
            if (projection.malformed) return failure(GeminiClient.Kind.MALFORMED, GeminiClient.MSG_MALFORMED);
            if (projection.empty) return failure(GeminiClient.Kind.EMPTY, GeminiClient.MSG_EMPTY);
            return new GeminiClient.Result(GeminiClient.Kind.OK, "", projection.values, projection.missing);
        } catch (UnknownHostException | ConnectException | SocketTimeoutException | NoRouteToHostException error) {
            return failure(GeminiClient.Kind.NETWORK, GeminiClient.MSG_NETWORK);
        } catch (IOException error) {
            String detail = error.getMessage() == null ? "" : error.getMessage().toLowerCase(Locale.ROOT);
            if (detail.contains("network") || detail.contains("host") || detail.contains("connect")
                    || detail.contains("timeout") || detail.contains("unreachable")) {
                return failure(GeminiClient.Kind.NETWORK, GeminiClient.MSG_NETWORK);
            }
            return failure(GeminiClient.Kind.FAILED, GeminiClient.MSG_FAILED);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static String endpoint(String provider) {
        return switch (normalize(provider)) {
            case PROVIDER_XAI -> XAI_ENDPOINT;
            case PROVIDER_HKUST -> HKUST_ENDPOINT;
            default -> null;
        };
    }

    private static GeminiClient.Result failure(GeminiClient.Kind kind, String message) {
        return new GeminiClient.Result(kind, message, new JSONObject(), Collections.emptyList());
    }

    private static String messageFor(GeminiClient.Kind kind) {
        return switch (kind) {
            case NETWORK -> GeminiClient.MSG_NETWORK;
            case BAD_KEY -> GeminiClient.MSG_BAD_KEY;
            case QUOTA -> GeminiClient.MSG_QUOTA;
            case MALFORMED -> GeminiClient.MSG_MALFORMED;
            case EMPTY -> GeminiClient.MSG_EMPTY;
            default -> GeminiClient.MSG_FAILED;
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
