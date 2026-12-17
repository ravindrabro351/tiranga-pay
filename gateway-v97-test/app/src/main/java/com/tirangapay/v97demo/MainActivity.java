package com.tirangapay.v97demo;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
public class MainActivity extends Activity {
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad,pad*2,pad,pad);
        TextView title = new TextView(this), status = new TextView(this);
        title.setText("Tiranga Pay   /   V97 TEST");
        title.setTextSize(23);
        title.setTextColor(0xff155543);
        box.addView(title);
        TextView info = new TextView(this);
        info.setText("Offline sample only. No money moves and no fund is unlocked.\n\nSample reference  000000000097\nAmount  ₹1,999.00\n");
        info.setTextSize(16);
        box.addView(info);
        Button run = new Button(this);
        run.setText("Run sample checks");
        run.setOnClickListener(v -> {
            DemoRecord d = new DemoRecord();
            status.setText("Wrong amount — " + d.check("000000000097",100) + "\nExact amount — " +
              d.check("000000000097",199900) + "\nRepeat — " + d.check("000000000097",199900));
        });
        box.addView(run);
        status.setTextSize(17);
        status.setPadding(0,pad,0,0);
        box.addView(status);
        setContentView(box);
    }
}
