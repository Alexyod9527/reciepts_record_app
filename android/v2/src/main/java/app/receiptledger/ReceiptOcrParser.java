package app.receiptledger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns recognized receipt text into suggested form values.
 * Nothing here is saved until the person confirms the form.
 */
public final class ReceiptOcrParser {
    private static final String[] LABELS = {
            "上貨點", "落貨點", "停車場費", "其他收費", "其他費用", "隧道費",
            "總收費", "車費", "包鐘", "超時", "停車費", "日期", "備註", "總數"
    };

    private static final Pattern TIME_RANGE = Pattern.compile(
            "(?<!\\d)(\\d{1,2})\\s*[:：.]\\s*(\\d{2})\\s*[-—–~～－]{1,4}\\s*(\\d{1,2})\\s*[:：.]\\s*(\\d{2})(?!\\d)");
    private static final Pattern TIME_COMPACT = Pattern.compile(
            "(?<!\\d)(\\d{3,4})\\s*[-—–~～－]{1,4}\\s*(\\d{3,4})(?!\\d)");
    private static final Pattern DATE_DMY = Pattern.compile(
            "日\\s*(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*年\\s*(20\\d{2})");
    private static final Pattern DATE_YMD = Pattern.compile(
            "(20\\d{2})\\s*年\\s*(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日");
    private static final Pattern MONEY = Pattern.compile("(?<!\\d)(\\d{1,5}(?:\\.\\d{1,2})?)(?!\\d)");
    private static final Pattern STRIKE = Pattern.compile("[/／\\\\×✕]");

    private ReceiptOcrParser() {}

    public static final class Proposal {
        public String date = "";
        public String startTime = "";
        public String endTime = "";
        public String pickup = "";
        public String dropoff = "";
        public String note = "";
        public String fare = "";
        public String tunnel = "";
        public String parking = "";
        public String other = "";
        public String totalHint = "";

        public String toJson() {
            return "{"
                    + "\"date\":" + quote(date)
                    + ",\"startTime\":" + quote(startTime)
                    + ",\"endTime\":" + quote(endTime)
                    + ",\"pickup\":" + quote(pickup)
                    + ",\"dropoff\":" + quote(dropoff)
                    + ",\"note\":" + quote(note)
                    + ",\"fare\":" + quote(fare)
                    + ",\"tunnel\":" + quote(tunnel)
                    + ",\"parking\":" + quote(parking)
                    + ",\"other\":" + quote(other)
                    + ",\"totalHint\":" + quote(totalHint)
                    + "}";
        }

        private static String quote(String value) {
            String text = value == null ? "" : value;
            StringBuilder out = new StringBuilder(text.length() + 2);
            out.append('"');
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                switch (c) {
                    case '\\':
                        out.append("\\\\");
                        break;
                    case '"':
                        out.append("\\\"");
                        break;
                    case '\n':
                    case '\r':
                        out.append(' ');
                        break;
                    default:
                        if (c >= 0x20) out.append(c);
                        break;
                }
            }
            out.append('"');
            return out.toString();
        }
    }

    public static Proposal parse(String raw) {
        Proposal proposal = new Proposal();
        if (raw == null || raw.trim().isEmpty()) return proposal;
        String normalized = normalizeDigits(raw);
        String kept = dropAdLines(normalized);
        fillTime(kept, proposal);
        fillDate(kept, proposal);
        fillLabeled(kept, proposal);
        return proposal;
    }

    private static String normalizeDigits(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '０' && c <= '９') out.append((char) ('0' + (c - '０')));
            else if (c == '：') out.append(':');
            else out.append(c);
        }
        return out.toString();
    }

    private static String dropAdLines(String text) {
        String[] lines = text.split("\\R");
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            if (isAdLine(line)) continue;
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    private static boolean isAdLine(String line) {
        if (containsLabel(line)) return false;
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.contains("whatsapp")
                || lower.contains("http")
                || lower.contains("www.")
                || lower.contains("facebook")
                || line.contains("熱線")
                || line.contains("搬屋")
                || line.contains("預約")
                || line.contains("搬板");
    }

    private static boolean containsLabel(String line) {
        for (String label : LABELS) {
            if (line.contains(label)) return true;
        }
        return false;
    }

    private static void fillTime(String text, Proposal proposal) {
        Matcher ranged = TIME_RANGE.matcher(text);
        while (ranged.find()) {
            String start = clock(ranged.group(1), ranged.group(2));
            String end = clock(ranged.group(3), ranged.group(4));
            if (!start.isEmpty() && !end.isEmpty()) {
                proposal.startTime = start;
                proposal.endTime = end;
                return;
            }
        }
        Matcher compact = TIME_COMPACT.matcher(text);
        while (compact.find()) {
            String start = compactClock(compact.group(1));
            String end = compactClock(compact.group(2));
            if (!start.isEmpty() && !end.isEmpty()) {
                proposal.startTime = start;
                proposal.endTime = end;
                return;
            }
        }
    }

    private static String clock(String hourText, String minuteText) {
        int hour = Integer.parseInt(hourText);
        int minute = Integer.parseInt(minuteText);
        if (hour > 23 || minute > 59) return "";
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    private static String compactClock(String digits) {
        String padded = digits.length() == 3 ? "0" + digits : digits;
        if (padded.length() != 4) return "";
        return clock(padded.substring(0, 2), padded.substring(2, 4));
    }

    private static void fillDate(String text, Proposal proposal) {
        Matcher boxes = DATE_DMY.matcher(text);
        if (boxes.find() && setDate(proposal, boxes.group(3), boxes.group(2), boxes.group(1))) return;
        Matcher ymd = DATE_YMD.matcher(text);
        if (ymd.find()) setDate(proposal, ymd.group(1), ymd.group(2), ymd.group(3));
    }

    private static boolean setDate(Proposal proposal, String year, String monthText, String dayText) {
        int month = Integer.parseInt(monthText);
        int day = Integer.parseInt(dayText);
        if (month < 1 || month > 12 || day < 1 || day > 31) return false;
        proposal.date = String.format(Locale.US, "%s-%02d-%02d", year, month, day);
        return true;
    }

    private static void fillLabeled(String text, Proposal proposal) {
        List<Mark> marks = findLabels(text);
        for (int i = 0; i < marks.size(); i++) {
            Mark mark = marks.get(i);
            int end = i + 1 < marks.size() ? marks.get(i + 1).start : text.length();
            String slice = text.substring(mark.start + mark.label.length(), end);
            boolean struck = STRIKE.matcher(slice).find();
            switch (mark.label) {
                case "上貨點":
                    proposal.pickup = cleanPlace(slice);
                    break;
                case "落貨點":
                    proposal.dropoff = cleanPlace(slice);
                    break;
                case "車費":
                    if (!struck) proposal.fare = firstMoney(slice);
                    break;
                case "隧道費":
                    if (!struck) proposal.tunnel = firstMoney(slice);
                    break;
                case "停車場費":
                case "停車費":
                    if (!struck && proposal.parking.isEmpty()) proposal.parking = firstMoney(slice);
                    break;
                case "其他收費":
                case "其他費用":
                    if (!struck && proposal.other.isEmpty()) proposal.other = firstMoney(slice);
                    break;
                case "總收費":
                case "總數":
                    if (proposal.totalHint.isEmpty()) proposal.totalHint = firstMoney(slice);
                    break;
                case "備註":
                    proposal.note = cleanNote(slice);
                    break;
                default:
                    break;
            }
        }
    }

    private static List<Mark> findLabels(String text) {
        List<String> ordered = new ArrayList<>();
        for (String label : LABELS) ordered.add(label);
        ordered.sort(Comparator.comparingInt(String::length).reversed());
        List<Mark> marks = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            String found = null;
            for (String label : ordered) {
                if (text.startsWith(label, i)) {
                    found = label;
                    break;
                }
            }
            if (found == null) {
                i++;
                continue;
            }
            marks.add(new Mark(found, i));
            i += found.length();
        }
        return marks;
    }

    private static String cleanPlace(String raw) {
        String text = raw.replace("中途點", " ");
        text = text.replaceAll("[/／|｜○●◯〇•·]+", " ");
        text = text.replaceAll("(?<=\\p{IsHan})\\s+(?=\\p{IsHan})", "");
        text = text.replaceAll("\\s+", " ").trim();
        text = text.replaceAll("^(?:[A-Za-z]{2,}[\\s._-]*)+", "");
        text = text.replaceAll("^[\\p{Punct}\\s]+|[\\p{Punct}\\s]+$", "").trim();
        if (text.matches("[\\p{Punct}\\s\\d]*") && !text.chars().anyMatch(ch -> Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN)) {
            return "";
        }
        if (text.length() > 60) text = text.substring(0, 60).trim();
        return text;
    }

    private static String cleanNote(String raw) {
        String text = raw.replaceAll("\\s+", " ").trim();
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("whatsapp") || lower.contains("http") || text.contains("熱線") || text.contains("搬屋")) {
            return "";
        }
        if (text.length() > 80) text = text.substring(0, 80).trim();
        return text;
    }

    private static String firstMoney(String slice) {
        Matcher matcher = MONEY.matcher(slice);
        while (matcher.find()) {
            String number = matcher.group(1);
            if (number.matches("20\\d{2}")) continue;
            if (isPhonePiece(slice, matcher.start(), matcher.end())) continue;
            double value = Double.parseDouble(number);
            if (value <= 0 || value > 100000) continue;
            if (number.endsWith(".0")) number = number.substring(0, number.length() - 2);
            if (number.endsWith(".00")) number = number.substring(0, number.length() - 3);
            return number;
        }
        return "";
    }

    private static boolean isPhonePiece(String slice, int start, int end) {
        int from = Math.max(0, start - 8);
        int to = Math.min(slice.length(), end + 8);
        String window = slice.substring(from, to);
        return Pattern.compile("\\d{4}\\D{0,3}\\d{4}").matcher(window).find();
    }

    private static final class Mark {
        final String label;
        final int start;

        Mark(String label, int start) {
            this.label = label;
            this.start = start;
        }
    }
}
