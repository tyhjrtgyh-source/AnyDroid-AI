package com.anydroid.ai;

import android.app.Application;
import com.anydroid.ai.net.TlsProvider;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        TlsProvider.install(this);
    }
}
