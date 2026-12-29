package app.target;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.widget.*;

/** Five equal rows to aim at: a field, a button, a password, a list and a last word. */
public final class Main extends Activity {
    private static void log(String s) { Log.i("TARGET", s); }
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().getAttributes().layoutInDisplayCutoutMode = 3;
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        EditText field = new EditText(this), secret = new EditText(this);
        field.setHint("힌트"); field.setInputType(InputType.TYPE_CLASS_TEXT); field.setImeOptions(3);
        field.setOnEditorActionListener((v, a, e) -> { log("enter=" + field.getText()); return true; });
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Button button = new Button(this);
        button.setText("보내기"); button.setOnClickListener(v -> log("sent=" + field.getText()));
        ListView list = new ListView(this);
        String[] rows = new String[200];
        for (int i = 0; i < 200; i++) rows[i] = "줄 " + i;
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, rows));
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { if (s == 0) log("top=" + v.getFirstVisiblePosition()); }
            @Override public void onScroll(AbsListView v, int a, int c, int t) { }
        });
        TextView last = new TextView(this);
        last.setText("길게"); last.setLongClickable(true);
        last.setOnLongClickListener(v -> { log("long"); return true; });
        for (View v : new View[]{field, button, secret, list, last}) all.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        secret.setOnFocusChangeListener((v, on) -> { if (on) log("secret focused"); else log("secret=" + secret.length()); });
        setContentView(all);
    }
}
