package app.receiptledger;

public class ParserCheck {
    private static int failures = 0;

    public static void main(String[] args) {
        handwrittenLayout();
        differentReceipt();
        struckOtherFee();
        compactAndFullwidthTime();
        garbageDoesNotInventAmounts();
        phoneNumberIsNotAFee();
        if (failures > 0) {
            System.err.println(failures + " failed");
            System.exit(1);
        }
        System.out.println("parser checks passed");
    }

    private static void handwrittenLayout() {
        String text = ""
                + "登記司機正式收據 13:30——15:20\n"
                + "上貨點 新蒲崗東蒲收場——永康街604室\n"
                + "落貨點 / 中途點\n"
                + "車費 $ 550蚊\n"
                + "包鐘 /\n"
                + "隧道費 $\n"
                + "停車場費 $ 41蚊\n"
                + "超時 / 分鐘\n"
                + "其他收費 $ /\n"
                + "日期 日 25 月 10 年 2026\n"
                + "總收費 $ 591蚊\n"
                + "Call車熱線：2337 1234\n"
                + "搬屋服務\n"
                + "WhatsApp 6467 5050 預約服務\n";
        ReceiptOcrParser.Proposal p = ReceiptOcrParser.parse(text);
        eq("date", "2026-10-25", p.date);
        eq("start", "13:30", p.startTime);
        eq("end", "15:20", p.endTime);
        check("pickup", p.pickup.contains("新蒲崗") && p.pickup.contains("604"), p.pickup);
        eq("dropoff", "", p.dropoff);
        eq("fare", "550", p.fare);
        eq("tunnel", "", p.tunnel);
        eq("parking", "41", p.parking);
        eq("other", "", p.other);
        eq("total", "591", p.totalHint);
        eq("note", "", p.note);
    }

    private static void differentReceipt() {
        String text = "09:15-11:00\n上貨點 觀塘成業街\n落貨點 沙田\n車費 80\n隧道費 15\n日 3 月 2 年 2024\n";
        ReceiptOcrParser.Proposal p = ReceiptOcrParser.parse(text);
        eq("d-date", "2024-02-03", p.date);
        eq("d-start", "09:15", p.startTime);
        eq("d-end", "11:00", p.endTime);
        eq("d-pickup", "觀塘成業街", p.pickup);
        eq("d-drop", "沙田", p.dropoff);
        eq("d-fare", "80", p.fare);
        eq("d-tunnel", "15", p.tunnel);
    }

    private static void struckOtherFee() {
        ReceiptOcrParser.Proposal p = ReceiptOcrParser.parse("其他收費 / 30\n總收費 100\n車費 70\n");
        eq("struck-other", "", p.other);
        eq("struck-fare", "70", p.fare);
        eq("struck-total", "100", p.totalHint);
    }

    private static void compactAndFullwidthTime() {
        ReceiptOcrParser.Proposal compact = ReceiptOcrParser.parse("1330——1520\n上貨點 倉庫\n");
        eq("c-start", "13:30", compact.startTime);
        eq("c-end", "15:20", compact.endTime);
        ReceiptOcrParser.Proposal wide = ReceiptOcrParser.parse("１３：３０－１５：２０\n日 1 月 12 年 2025\n");
        eq("w-start", "13:30", wide.startTime);
        eq("w-end", "15:20", wide.endTime);
        eq("w-date", "2025-12-01", wide.date);
    }

    private static void garbageDoesNotInventAmounts() {
        String text = "$30—IS;3\n登記司機正式收據\n上貨點\n落貨點\n總收費\n熱線 2337 1234\n";
        ReceiptOcrParser.Proposal p = ReceiptOcrParser.parse(text);
        eq("g-start", "", p.startTime);
        eq("g-fare", "", p.fare);
        eq("g-parking", "", p.parking);
        eq("g-total", "", p.totalHint);
        eq("g-pickup", "", p.pickup);
    }

    private static void phoneNumberIsNotAFee() {
        ReceiptOcrParser.Proposal p = ReceiptOcrParser.parse("車費 2337 1234\n總收費 6467 5050\n");
        eq("phone-fare", "", p.fare);
        eq("phone-total", "", p.totalHint);
    }

    private static void eq(String name, String expected, String actual) {
        if (!expected.equals(actual)) {
            failures++;
            System.err.println(name + " expected [" + expected + "] got [" + actual + "]");
        }
    }

    private static void check(String name, boolean ok, String actual) {
        if (!ok) {
            failures++;
            System.err.println(name + " failed, got [" + actual + "]");
        }
    }
}
