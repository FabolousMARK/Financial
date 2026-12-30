package APPID;
import android.app.*;
import android.net.Uri;
import android.view.View;
import android.widget.*;
import android.content.res.Configuration;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.annotation.ActivityCallback;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.service.notification.*;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.regex.*;
import org.json.*;

public class MainActivity extends BridgeActivity {
  @Override public void onCreate(Bundle b) { registerPlugin(Blu.class); super.onCreate(b); }

  static synchronized JSONArray queue(Context c) {
    try { return new JSONArray(c.getSharedPreferences("blu", 0).getString("q", "[]")); }
    catch (Exception e) { return new JSONArray(); }
  }
  static synchronized void store(Context c, JSONArray a) {
    c.getSharedPreferences("blu", 0).edit().putString("q", a.toString()).commit();
  }
  static synchronized void remove(Context c, String id) {
    JSONArray a = queue(c), out = new JSONArray();
    for (int i = 0; i < a.length(); i++) {
      JSONObject o = a.optJSONObject(i);
      if (o != null && !o.optString("id").equals(id)) out.put(o);
    }
    store(c, out);
  }
  static String clean(String s) {
    StringBuilder r = new StringBuilder();
    for (char ch : s.toCharArray()) {
      if (ch >= '۰' && ch <= '۹') r.append((char) ('0' + ch - '۰'));
      else if (ch >= '٠' && ch <= '٩') r.append((char) ('0' + ch - '٠'));
      else if (ch == 'ي') r.append('ی');
      else if (ch == '٬') r.append(',');
      else if (Character.getType(ch) != Character.FORMAT) r.append(ch);
    }
    return r.toString();
  }

  static JSONObject cfg(Context c) {
    try { return new JSONObject(c.getSharedPreferences("blu", 0).getString("cfg", "{}")); }
    catch (Exception e) { return new JSONObject(); }
  }
  static JSONObject find(Context c, String id) {
    JSONArray a = queue(c);
    for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("id").equals(id)) return a.optJSONObject(i);
    return null;
  }
  static synchronized void decide(Context c, String id, String cat, String note, String loan) {
    JSONArray a = queue(c);
    for (int i = 0; i < a.length(); i++) {
      JSONObject o = a.optJSONObject(i);
      if (o.optString("id").equals(id)) try {
        o.put("cat", cat).put("note", note).put("loan", loan).put("at", System.currentTimeMillis());
      } catch (JSONException e) {}
    }
    store(c, a);
  }
  static PendingIntent act(Context c, String id, String cat) {
    Intent i = new Intent(c, Act.class).setData(Uri.parse("blu:" + Uri.encode(id + cat))).putExtra("id", id).putExtra("cat", cat);
    return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }
  static void post(Context c, String id) {
    JSONObject o = find(c, id);
    if (o == null) return;
    NotificationManager n = c.getSystemService(NotificationManager.class);
    n.createNotificationChannel(new NotificationChannel("blu", "تراکنش بلو", NotificationManager.IMPORTANCE_HIGH));
    Intent w = new Intent(c, Win.class).setData(Uri.parse("blu:" + Uri.encode(id))).putExtra("id", id);
    boolean done = o.has("cat") && !o.optString("cat").isEmpty();
    Notification.Builder b = new Notification.Builder(c, "blu")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(done ? "ثبت شد: " + o.optString("cat") : "تراکنش منتظر تأیید (" + queue(c).length() + ")")
        .setContentText((o.optString("type").equals("in") ? "+" : "-") + String.format("%,d", o.optLong("amount") / 10) + " تومان" + (done ? "" : " · برای بقیهٔ دسته‌ها بزن روش"))
        .setContentIntent(PendingIntent.getActivity(c, 0, w, PendingIntent.FLAG_IMMUTABLE));
    if (done) {
      b.setTimeoutAfter(8000).addAction(new Notification.Action.Builder(null, "برگرداندن", act(c, id, "")).build());
    } else {
      JSONArray three = cfg(c).optJSONArray("n3");
      for (int i = 0; three != null && i < Math.min(3, three.length()); i++)
        b.addAction(new Notification.Action.Builder(null, three.optString(i), act(c, id, three.optString(i))).build());
    }
    n.notify(id.hashCode(), b.build());
  }
  public static class Act extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
      decide(c, i.getStringExtra("id"), i.getStringExtra("cat"), "", "");
      post(c, i.getStringExtra("id"));
    }
  }
  public static class Win extends Activity {
    String id, cat = "", loan = "";
    LinearLayout box, loans;
    Button pressed, pressedLoan;
    @Override protected void onCreate(Bundle s) {
      boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
      setTheme(night ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
      super.onCreate(s);
      show(getIntent().getStringExtra("id"));
    }
    Button btn(LinearLayout row, String text, View.OnClickListener l) {
      Button b = new Button(this);
      b.setText(text); b.setAllCaps(false); b.setTextSize(12); b.setOnClickListener(l);
      row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
      return b;
    }
    LinearLayout row(LinearLayout parent) {
      LinearLayout r = new LinearLayout(this);
      parent.addView(r);
      return r;
    }
    void grid(JSONArray list, int per) {
      LinearLayout r = null;
      for (int i = 0; list != null && i < list.length(); i++) {
        if (i % per == 0) r = row(box);
        final String c = list.optString(i);
        btn(r, c, v -> pick((Button) v, c));
      }
    }
    void pick(Button b, String c) {
      if (pressed != null) pressed.setAlpha(1);
      pressed = b; b.setAlpha(.45f); cat = c; loan = "";
      loans.removeAllViews();
      if (!c.contains("وام")) return;
      JSONArray l = cfg(this).optJSONArray("loans");
      for (int i = 0; l != null && i < l.length(); i++) {
        final JSONObject x = l.optJSONObject(i);
        btn(row(loans), x.optString("title"), v -> {
          if (pressedLoan != null) pressedLoan.setAlpha(1);
          pressedLoan = (Button) v; v.setAlpha(.45f); loan = x.optString("id");
        });
      }
    }
    void show(String wanted) {
      JSONObject o = find(this, wanted);
      if (o == null) { finish(); return; }
      id = wanted; cat = ""; loan = ""; pressed = null;
      box = new LinearLayout(this);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
      box.setPadding(32, 32, 32, 32);
      TextView t = new TextView(this);
      t.setTextSize(18);
      t.setText("منتظر: " + queue(this).length() + "\n" + (o.optString("type").equals("in") ? "واریز " : "برداشت ")
          + String.format("%,d", o.optLong("amount") / 10) + " تومان"
          + (cfg(this).optBoolean("hide") ? "" : "\nموجودی " + String.format("%,d", o.optLong("balance") / 10)));
      box.addView(t);
      EditText note = new EditText(this);
      note.setHint("توضیح (اختیاری)");
      box.addView(note);
      grid(cfg(this).optJSONArray("w8"), 4);
      grid(cfg(this).optJSONArray("n3"), 3);
      loans = new LinearLayout(this);
      loans.setOrientation(LinearLayout.VERTICAL);
      box.addView(loans);
      btn(row(box), "ثبت", v -> {
        JSONArray l = cfg(this).optJSONArray("loans");
        if (cat.isEmpty() || (cat.contains("وام") && loan.isEmpty() && l != null && l.length() > 0)) {
          Toast.makeText(this, "دسته (و وام) را انتخاب کن", Toast.LENGTH_SHORT).show();
          return;
        }
        decide(this, id, cat, note.getText().toString(), loan);
        getSystemService(NotificationManager.class).cancel(id.hashCode());
        JSONArray a = queue(this);
        for (int i = 0; i < a.length(); i++)
          if (a.optJSONObject(i).optString("cat").isEmpty()) { show(a.optJSONObject(i).optString("id")); return; }
        finish();
      });
      LinearLayout last = row(box);
      btn(last, "بعداً", v -> finish());
      btn(last, "باز کردن برنامه", v -> { startActivity(new Intent(this, MainActivity.class)); finish(); });
      ScrollView sv = new ScrollView(this);
      sv.addView(box);
      setContentView(sv);
    }
  }

  public static class Listener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification s) {
      try {
        if (s.getPackageName().equals(getPackageName())) return;
        Bundle x = s.getNotification().extras;
        String title = clean(String.valueOf(x.getCharSequence(Notification.EXTRA_TITLE, "")));
        CharSequence big = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        String body = clean(String.valueOf(big != null ? big : x.getCharSequence(Notification.EXTRA_TEXT, "")));
        if (!(s.getPackageName().contains("blu") || title.contains("بلو"))) return;
        Matcher bal = Pattern.compile("موجودی\\s*:?\\s*([\\d,]+)").matcher(body);
        if (!bal.find()) return;
        Matcher amt = Pattern.compile("([\\d,]+)\\s*ریال").matcher(body.substring(0, bal.start()));
        if (!amt.find()) return;
        String type = body.contains("به حساب") ? "in" : body.contains("از حساب") ? "out" : null;
        if (type == null) return;
        long amount = Long.parseLong(amt.group(1).replace(",", ""));
        long balance = Long.parseLong(bal.group(1).replace(",", ""));
        String id = type + amount + "_" + balance;
        SharedPreferences p = getSharedPreferences("blu", 0);
        if (id.equals(p.getString("last", ""))) return;
        JSONArray a = queue(this);
        a.put(new JSONObject().put("id", id).put("type", type).put("amount", amount)
            .put("balance", balance).put("ts", s.getPostTime()));
        store(this, a);
        p.edit().putString("last", id).commit();
        post(this, id);
      } catch (Exception e) { android.util.Log.e("blu", "parse", e); }
    }
  }

  @CapacitorPlugin(name = "Blu")
  public static class Blu extends Plugin {
    @PluginMethod public void get(PluginCall call) {
      String on = Settings.Secure.getString(getContext().getContentResolver(), "enabled_notification_listeners");
      JSObject r = new JSObject();
      r.put("enabled", on != null && on.contains(getContext().getPackageName()));
      r.put("items", queue(getContext()).toString());
      call.resolve(r);
    }
    @PluginMethod public void config(PluginCall call) {
      getContext().getSharedPreferences("blu", 0).edit().putString("cfg", call.getString("json", "{}")).apply();
      call.resolve();
    }
    @PluginMethod public void auth(PluginCall call) {
      KeyguardManager k = getContext().getSystemService(KeyguardManager.class);
      if (!k.isDeviceSecure()) { call.resolve(new JSObject().put("ok", true)); return; }
      startActivityForResult(call, k.createConfirmDeviceCredentialIntent("دخل‌وخرج", null), "authDone");
    }
    @ActivityCallback private void authDone(PluginCall call, ActivityResult r) {
      if (call != null) call.resolve(new JSObject().put("ok", r.getResultCode() == Activity.RESULT_OK));
    }
    @PluginMethod public void done(PluginCall call) { remove(getContext(), call.getString("id")); call.resolve(); }
    @PluginMethod public void settings(PluginCall call) {
      getActivity().startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
      call.resolve();
    }
  }
}
