/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import com.android.inputmethod.latin.R;

/** Native rendering of the user's compact harmonic-ribbon demo. No WebView or network assets. */
public final class VoiceToolbarView extends LinearLayout {
    private static final int ACCENT=0xff6453a8, LIGHT=0xff8b7ad8, CYAN=0xff38bdf8;
    private final android.text.TextPaint paint=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Control stop, pause;
    private final Ribbon ribbon;
    private final float density;
    private final boolean dark;
    private final int surface, pill, neutral, ink;
    private LocalVoiceInput.State state=LocalVoiceInput.State.LISTENING;
    private float target, energy, phase;
    private long lastFrame;
    private boolean ticking;
    private final Runnable tick=new Runnable(){ public void run(){
        ticking=false;
        if(!shouldAnimate())return;
        long now=SystemClock.uptimeMillis();float dt=Math.min(.05f,(now-lastFrame)/1000f);lastFrame=now;
        phase+=dt;energy+=(target-energy)*(target>energy?.42f:.16f);
        invalidate();ribbon.invalidate();pause.invalidate();
        schedule();
    }};
    public VoiceToolbarView(Context context) {
        super(context);density=getResources().getDisplayMetrics().density;
        dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        surface=dark?0xff25232c:0xfff3f1f6;pill=dark?0xff34313d:Color.WHITE;
        neutral=dark?0xff494450:0xffe7e3ec;ink=dark?0xffeee8f3:0xff49454f;
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setBackgroundColor(surface);setWillNotDraw(false);setClickable(true);
        setPadding(dp(2),0,dp(2),0);
        stop=new Control(context,false);pause=new Control(context,true);ribbon=new Ribbon(context);
        stop.setContentDescription(getResources().getString(R.string.voice_stop));
        addView(stop,new LayoutParams(dp(48),LayoutParams.MATCH_PARENT));
        LayoutParams center=new LayoutParams(0,LayoutParams.MATCH_PARENT,1);center.setMargins(0,dp(3),0,dp(3));
        addView(ribbon,center);
        addView(pause,new LayoutParams(dp(48),LayoutParams.MATCH_PARENT));
        setState(LocalVoiceInput.State.LISTENING,()->{},()->{});
    }
    private int dp(float n){return Math.round(n*density);}
    public void setState(LocalVoiceInput.State value,Runnable stopAction,Runnable pauseAction) {
        state=value;
        boolean finishing=state==LocalVoiceInput.State.FINISHING;
        stop.setEnabled(!finishing);pause.setEnabled(!finishing);
        stop.setOnClickListener(v->stopAction.run());pause.setOnClickListener(v->pauseAction.run());
        pause.setContentDescription(getResources().getString(state==LocalVoiceInput.State.PAUSED?R.string.voice_resume:R.string.voice_pause));
        int description=state==LocalVoiceInput.State.PAUSED?R.string.voice_paused:
            finishing?R.string.voice_finishing:state==LocalVoiceInput.State.SPEAKING?R.string.voice_speaking:
            state==LocalVoiceInput.State.PROCESSING?R.string.voice_processing:R.string.voice_listening;
        ribbon.setContentDescription(getResources().getString(description));
        if(state==LocalVoiceInput.State.PAUSED){target=energy=0;stopTicks();}
        else schedule();
        invalidate();ribbon.invalidate();pause.invalidate();stop.invalidate();
    }
    public void setLevel(float level) {target=Math.max(0,Math.min(1,level));schedule();if(!shouldAnimate()){energy=target;ribbon.invalidate();}}
    private boolean reducedMotion() {
        return Build.VERSION.SDK_INT>=26?!ValueAnimator.areAnimatorsEnabled():
                Settings.Global.getFloat(getContext().getContentResolver(),Settings.Global.ANIMATOR_DURATION_SCALE,1)==0;
    }
    private boolean shouldAnimate(){return isAttachedToWindow()&&isShown()&&getWindowVisibility()==VISIBLE
            &&state!=LocalVoiceInput.State.PAUSED&&!reducedMotion();}
    private void schedule(){if(!ticking&&shouldAnimate()){ticking=true;lastFrame=SystemClock.uptimeMillis();postOnAnimationDelayed(tick,32);}}
    private void stopTicks(){removeCallbacks(tick);ticking=false;}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();schedule();}
    @Override protected void onDetachedFromWindow(){stopTicks();super.onDetachedFromWindow();}
    @Override protected void onVisibilityChanged(View v,int visibility){super.onVisibilityChanged(v,visibility);if(ribbon!=null){if(isShown())schedule();else stopTicks();}}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==VISIBLE)schedule();else stopTicks();}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        if(state==LocalVoiceInput.State.PAUSED)return;
        // Thin animated edge, as in the supplied demo; reuse the same paint/path for the ribbons.
        float sweep=(float)Math.sin(phase*1.8)*getWidth()*.2f;
        paint.setShader(new LinearGradient(sweep,0,getWidth()+sweep,0,
                new int[]{Color.TRANSPARENT,ACCENT,CYAN,ACCENT,Color.TRANSPARENT},null,Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);paint.setAlpha(190);canvas.drawRect(0,0,getWidth(),dp(2),paint);
        paint.setShader(null);paint.setAlpha(255);
    }
    private final class Control extends View {
        private final boolean toggles;
        Control(Context c,boolean toggle){super(c);toggles=toggle;setClickable(true);setFocusable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);}
        @Override protected void drawableStateChanged(){super.drawableStateChanged();invalidate();}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");}
        @Override protected void onDraw(Canvas c){
            float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(dp(16),getHeight()/2f-dp(2));
            int saved=c.save();if(isPressed())c.scale(.94f,.94f,x,y);
            paint.setStyle(Paint.Style.FILL);paint.setColor(toggles?ACCENT:neutral);paint.setAlpha(isEnabled()?255:110);c.drawCircle(x,y,r,paint);
            if(toggles&&state!=LocalVoiceInput.State.PAUSED&&state!=LocalVoiceInput.State.FINISHING&&!reducedMotion()){
                float cycle=(phase%1.5f)/1.5f;paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));
                paint.setColor(LIGHT);paint.setAlpha((int)(100*(1-cycle)));c.drawCircle(x,y,r+dp(4)*cycle,paint);
            }
            paint.setAlpha(isEnabled()?255:110);paint.setColor(toggles?Color.WHITE:ink);paint.setStrokeWidth(dp(2));paint.setStrokeCap(Paint.Cap.ROUND);
            if(!toggles){paint.setStyle(Paint.Style.STROKE);c.drawLine(x-dp(4),y-dp(4),x+dp(4),y+dp(4),paint);c.drawLine(x+dp(4),y-dp(4),x-dp(4),y+dp(4),paint);}
            else if(state==LocalVoiceInput.State.PAUSED){
                paint.setStyle(Paint.Style.FILL);c.drawRoundRect(x-dp(2.5f),y-dp(7),x+dp(2.5f),y+dp(2),dp(2.5f),dp(2.5f),paint);
                paint.setStyle(Paint.Style.STROKE);c.drawArc(x-dp(5),y-dp(5),x+dp(5),y+dp(5),0,180,false,paint);
                c.drawLine(x,y+dp(5),x,y+dp(8),paint);c.drawLine(x-dp(3),y+dp(8),x+dp(3),y+dp(8),paint);
            }else{paint.setStyle(Paint.Style.FILL);c.drawRoundRect(x-dp(5),y-dp(6),x-dp(2),y+dp(6),dp(1),dp(1),paint);c.drawRoundRect(x+dp(2),y-dp(6),x+dp(5),y+dp(6),dp(1),dp(1),paint);}
            if(isFocused()){paint.setStyle(Paint.Style.STROKE);paint.setColor(CYAN);paint.setAlpha(255);c.drawCircle(x,y,r+dp(2),paint);}
            paint.setAlpha(255);c.restoreToCount(saved);
        }
    }
    private final class Ribbon extends View {
        private final Path path=new Path();
        private final float[] amplitudes={1,.88f,.76f},freqs={2.2f,3.1f,4.2f},speeds={4.6f,-3.5f,5.7f},widths={2.1f,1.6f,1.3f};
        private final int[] colors={ACCENT,LIGHT,CYAN},alphas={230,173,148};
        Ribbon(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);}
        @Override protected void onDraw(Canvas c){
            float h=Math.min(dp(34),getHeight()),top=(getHeight()-h)/2,mid=getHeight()/2f;
            paint.setStyle(Paint.Style.FILL);paint.setColor(pill);paint.setAlpha(255);
            c.drawRoundRect(0,top,getWidth(),top+h,h/2,h/2,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density*.6f);paint.setColor(dark?0xff514c5d:0xffe4e0e8);
            c.drawRoundRect(density*.5f,top+density*.5f,getWidth()-density*.5f,top+h-density*.5f,h/2,h/2,paint);
            int dot=state==LocalVoiceInput.State.PAUSED?0xff94a3b8:state==LocalVoiceInput.State.SPEAKING?0xff10b981:
                state==LocalVoiceInput.State.PROCESSING||state==LocalVoiceInput.State.FINISHING?CYAN:LIGHT;
            paint.setStyle(Paint.Style.FILL);paint.setColor(dot);c.drawCircle(dp(13),mid,dp(3.5f),paint);
            float left=dp(26),right=getWidth()-dp(12);
            if(state==LocalVoiceInput.State.PAUSED||state==LocalVoiceInput.State.FINISHING){
                String label=getResources().getString(state==LocalVoiceInput.State.PAUSED?R.string.voice_paused:R.string.voice_finishing);
                paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));paint.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);
                label=android.text.TextUtils.ellipsize(label,paint,Math.max(0,right-dp(36)),android.text.TextUtils.TruncateAt.END).toString();
                float textWidth=paint.measureText(label),chipWidth=textWidth+dp(16);
                paint.setColor(neutral);c.drawRoundRect(right-chipWidth,mid-dp(10),right,mid+dp(10),dp(10),dp(10),paint);
                paint.setColor(ink);c.drawText(label,right-chipWidth+dp(8),mid-(paint.ascent()+paint.descent())/2,paint);
                right-=chipWidth+dp(8);
            }
            if(right<=left)return;
            // RMS alone includes fans and room noise. Animate the ribbon only while VAD
            // reports speech; listening/processing remain visible through their status dots.
            float level=state==LocalVoiceInput.State.SPEAKING
                    ? Math.min(1f,(float)Math.sqrt(energy)*1.65f) : 0;
            for(int layer=0;layer<3;layer++){
                path.reset();float max=h*.44f*level*amplitudes[layer];
                for(int i=0;i<=64;i++){
                    double n=i/64.0;float x=left+(float)n*(right-left);
                    // Broader peaks and a second harmonic keep the waves lively without multiplying
                    // two oscillations down to a tiny amplitude. Bound peaks inside the pill.
                    double wave=.78*Math.sin(n*Math.PI*freqs[layer]+phase*speeds[layer]+layer*1.4)
                            +.22*Math.sin(n*Math.PI*(freqs[layer]+1.7)-phase*2.1+layer);
                    float y=mid+(float)(wave*max*Math.pow(Math.sin(n*Math.PI),.65));
                    if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
                }
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(widths[layer]*density);paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(colors[layer]);paint.setAlpha(state==LocalVoiceInput.State.PAUSED?89:alphas[layer]);c.drawPath(path,paint);
            }
            paint.setAlpha(255);
        }
    }
}
