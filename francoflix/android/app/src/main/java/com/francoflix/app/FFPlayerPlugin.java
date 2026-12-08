package com.francoflix.app;

import android.content.Intent;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Abre el reproductor nativo (PlayerActivity) desde la app web. */
@CapacitorPlugin(name = "FFPlayer")
public class FFPlayerPlugin extends Plugin {

    @PluginMethod
    public void isAvailable(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("available", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void play(PluginCall call) {
        JSArray items = call.getArray("items");
        if (items == null || items.length() == 0) { call.reject("No hay nada para reproducir."); return; }
        Intent intent = new Intent(getContext(), PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_ITEMS, items.toString());
        Integer index = call.getInt("index", 0);
        intent.putExtra(PlayerActivity.EXTRA_INDEX, index == null ? 0 : index);
        Double start = call.getDouble("startMs", 0d);
        intent.putExtra(PlayerActivity.EXTRA_START, start == null ? 0L : start.longValue());
        intent.putExtra(PlayerActivity.EXTRA_SHOW, call.getString("show", ""));
        startActivityForResult(call, intent, "onPlayerResult");
    }

    @ActivityCallback
    private void onPlayerResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject ret = new JSObject();
        Intent data = result.getData();
        if (data != null) {
            ret.put("index", data.getIntExtra("index", 0));
            ret.put("positionMs", data.getLongExtra("positionMs", 0L));
            ret.put("durationMs", data.getLongExtra("durationMs", 0L));
            ret.put("ended", data.getBooleanExtra("ended", false));
        } else {
            ret.put("index", 0);
            ret.put("positionMs", 0);
            ret.put("durationMs", 0);
            ret.put("ended", false);
        }
        call.resolve(ret);
    }
}
