package com.pilotroster;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static class Duty {
        String title, flight, from, to, terminal, kind;
        long start, end, report;
    }

    private LinearLayout root;
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dayFmt = new SimpleDateFormat("EEE d", Locale.getDefault());

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#05070C"));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 64);
        scroll.addView(root);
        setContentView(scroll);
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 1);
        } else render();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        render();
    }

    @Override protected void onResume() { super.onResume(); if (root != null) render(); }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 6, 0, 6);
        return t;
    }

    private List<Duty> loadDuties() {
        List<Duty> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, now - 7L * 86400000);
        ContentUris.appendId(builder, now + 60L * 86400000);
        String[] cols = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.CALENDAR_DISPLAY_NAME};
        long pendingReport = 0;
        try (Cursor c = getContentResolver().query(builder.build(), cols, null, null,
                CalendarContract.Instances.BEGIN + " ASC")) {
            if (c == null) return out;
            while (c.moveToNext()) {
                String title = c.getString(0) == null ? "" : c.getString(0);
                String notes = c.getString(3) == null ? "" : c.getString(3);
                String cal = c.getString(4) == null ? "" : c.getString(4);
                if (!cal.toLowerCase().contains("crew access")) continue;
                if (title.contains("Check In")) { pendingReport = c.getLong(1); continue; }
                if (title.contains("Check Out") || title.contains("Layover")) continue;
                Duty d = new Duty();
                d.title = title.replaceAll("^[^\\w]+", "").trim();
                d.start = c.getLong(1); d.end = c.getLong(2);
                d.report = pendingReport > 0 ? pendingReport : d.start - 3600000;
                pendingReport = 0;
                Matcher fn = Pattern.compile("Flight Number:\\s*([A-Z0-9]{2}\\s?\\d{1,4})").matcher(notes);
                d.flight = fn.find() ? fn.group(1).replace(" ", "") : null;
                Matcher sec = Pattern.compile("([A-Z]{3})\\s*[→>\\-–]\\s*([A-Z]{3})").matcher(title);
                if (sec.find()) { d.from = sec.group(1); d.to = sec.group(2); }
                Matcher term = Pattern.compile("TERMINAL:\\s*(\\d)").matcher(notes);
                d.terminal = term.find() ? "T" + term.group(1) : null;
                String up = (title + " " + notes).toUpperCase();
                d.kind = up.contains("STANDBY") || up.contains("SBY") ? "Standby"
                        : up.contains("DEADHEAD") ? "Deadhead"
                        : up.contains("TRAINING") ? "Training"
                        : up.contains("LEAVE") || up.contains("DUTY TYPE: PL") ? "Leave"
                        : up.contains("DAY OFF") || up.contains("REST") || up.contains("GOFF") ? "Day off"
                        : d.flight != null ? "Flight" : "Duty";
                out.add(d);
            }
        } catch (SecurityException e) { /* permission not granted yet */ }
        return out;
    }

    private void render() {
        root.removeAllViews();
        int white = Color.WHITE, grey = Color.parseColor("#9AA3B2"),
            green = Color.parseColor("#2EE66B"), amber = Color.parseColor("#FFB300");
        List<Duty> duties = loadDuties();
        long now = System.currentTimeMillis();
        Duty next = null;
        for (Duty d : duties) if (d.end > now) { next = d; break; }

        if (next == null) {
            root.addView(text("✈️ PilotRoster", 26, white, true));
            root.addView(text(duties.isEmpty()
                    ? "No Crew Access calendar found yet.\nAllow calendar permission and make sure Crew Access is syncing to this phone's calendar."
                    : "No upcoming duty. Enjoy your time off 🏠", 16, grey, false));
        } else {
            root.addView(text((next.flight != null ? next.flight : next.title) + "  ↗", 24, white, true));
            long ms = next.report - now;
            String count = ms <= 0 ? "Report now" : String.format(Locale.getDefault(),
                    "In %d:%02d:%02d", ms / 3600000, (ms / 60000) % 60, (ms / 1000) % 60);
            root.addView(text(count, 16, green, true));
            Calendar rep = Calendar.getInstance(); rep.setTimeInMillis(next.report);
            Calendar today = Calendar.getInstance();
            String label = rep.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
                    ? "Report today" : "Report " + new SimpleDateFormat("EEEE d MMM", Locale.getDefault()).format(new Date(next.report));
            root.addView(text(label, 17, grey, false));
            root.addView(text(timeFmt.format(new Date(next.report))
                    + (next.terminal != null ? "   " + next.terminal : ""), 52, white, true));
            root.addView(text("Departs " + timeFmt.format(new Date(next.start))
                    + (next.from != null ? "   " + next.from + " → " + next.to : ""), 17, grey, false));
        }

        root.addView(text("\nComing up", 19, white, true));
        int shown = 0;
        for (Duty d : duties) {
            if (d.end <= now || shown++ >= 10) continue;
            String route = d.from != null ? "  " + d.from + (d.terminal != null ? " " + d.terminal : "") + "–" + d.to : "";
            root.addView(text(dayFmt.format(new Date(d.start)) + "   "
                    + (d.flight != null ? d.flight : d.title) + route + "   "
                    + timeFmt.format(new Date(d.start)) + "–" + timeFmt.format(new Date(d.end)), 15, white, false));
        }

        root.addView(text("\nNext 7 days", 19, white, true));
        LinearLayout week = new LinearLayout(this);
        week.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            Calendar day = Calendar.getInstance();
            day.set(Calendar.HOUR_OF_DAY, 0); day.set(Calendar.MINUTE, 0);
            day.add(Calendar.DAY_OF_YEAR, i);
            boolean flying = false, any = false;
            for (Duty d : duties) {
                Calendar ds = Calendar.getInstance(); ds.setTimeInMillis(d.start);
                if (ds.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)
                        && ds.get(Calendar.YEAR) == day.get(Calendar.YEAR)) {
                    any = true; if ("Flight".equals(d.kind)) flying = true;
                }
            }
            TextView tile = text(new SimpleDateFormat("EEE", Locale.getDefault()).format(day.getTime())
                    + "\n" + (flying ? "✈️" : any ? "🏠" : "–"), 15, flying ? green : grey, true);
            tile.setGravity(Gravity.CENTER);
            tile.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            week.addView(tile);
        }
        root.addView(week);
        root.addView(text("\n⚠️ Unofficial personal project — not approved by any airline. "
                + "Always verify against your official roster. Your calendar stays on this phone.", 12, grey, false));
    }
}
