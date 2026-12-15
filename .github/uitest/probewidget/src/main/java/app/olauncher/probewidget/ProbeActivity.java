package app.olauncher.probewidget;

import android.app.Activity;
import android.os.Bundle;

/** Started once by the test: a package never opened is "stopped" and its widgets stay masked. */
public class ProbeActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        finish();
    }
}
