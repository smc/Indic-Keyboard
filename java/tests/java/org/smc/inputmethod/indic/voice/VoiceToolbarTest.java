/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.view.*;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidJUnit4.class)
public class VoiceToolbarTest {
    @Test public void controlsAndStatePreviews() throws Exception {
        android.app.Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
        Context base=instrumentation.getTargetContext();
        for(boolean dark:new boolean[]{false,true}) {
            Configuration config=new Configuration(base.getResources().getConfiguration());
            config.uiMode=(config.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|(dark?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
            Context context=base.createConfigurationContext(config);
            instrumentation.runOnMainSync(()->{
                VoiceToolbarView view=new VoiceToolbarView(context);
                int w=(int)(360*context.getResources().getDisplayMetrics().density),h=(int)(40*context.getResources().getDisplayMetrics().density);
                Bitmap bitmap=Bitmap.createBitmap(w,h*5,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);
                AtomicInteger stops=new AtomicInteger(),pauses=new AtomicInteger();
                int row=0;
                for(LocalVoiceInput.State state:LocalVoiceInput.State.values()) {
                    view.setState(state,stops::incrementAndGet,pauses::incrementAndGet);view.setLevel(.85f);
                    view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);
                    canvas.save();canvas.translate(0,row++*h);view.draw(canvas);canvas.restore();
                    assertEquals(3,view.getChildCount()); // Stop, ribbon, Pause/Resume; no Cancel.
                    assertEquals("Stop voice typing",view.getChildAt(0).getContentDescription().toString());
                    if(state==LocalVoiceInput.State.PAUSED)assertEquals("Resume microphone",view.getChildAt(2).getContentDescription().toString());
                    if(state==LocalVoiceInput.State.FINISHING){assertFalse(view.getChildAt(0).isEnabled());assertFalse(view.getChildAt(2).isEnabled());}
                }
                view.setState(LocalVoiceInput.State.LISTENING,stops::incrementAndGet,pauses::incrementAndGet);
                view.getChildAt(0).performClick();view.getChildAt(2).performClick();assertEquals(1,stops.get());assertEquals(1,pauses.get());
                File output=new File(base.getFilesDir(),"voice-test/toolbar-"+(dark?"dark":"light")+".png");output.getParentFile().mkdirs();
                try(FileOutputStream file=new FileOutputStream(output)){bitmap.compress(Bitmap.CompressFormat.PNG,100,file);}
                catch(IOException e){throw new RuntimeException(e);}finally{bitmap.recycle();}
            });
        }
    }
}
