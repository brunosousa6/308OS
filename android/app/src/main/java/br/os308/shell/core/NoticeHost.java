package br.os308.shell.core;

import android.content.Context;
import android.widget.Toast;

/** Quem mostra avisos curtos no visual do 308 OS (a Activity do Shell). Fora dela resta o Toast do Android. */
public interface NoticeHost {
    void notice(CharSequence text);

    static void show(Context c, CharSequence text) {
        if (c instanceof NoticeHost) ((NoticeHost) c).notice(text);
        else Toast.makeText(c, text, Toast.LENGTH_LONG).show();
    }
}
