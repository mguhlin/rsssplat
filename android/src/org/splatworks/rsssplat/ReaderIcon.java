package org.splatworks.rsssplat;
import android.graphics.*;import android.graphics.drawable.Drawable;
/** Small local vector icons, with native accessible names supplied by their controls. */
final class ReaderIcon extends Drawable {
 private final String name;private final Paint paint=new Paint(3);private int color;
 ReaderIcon(String name,int color){this.name=name;this.color=color;}
 public void draw(Canvas canvas){Rect b=getBounds();canvas.save();float side=Math.min(b.width(),b.height());canvas.translate(b.left+(b.width()-side)/2f,b.top+(b.height()-side)/2f);canvas.scale(side/24f,side/24f);if((name.equals("back")||name.equals("previous")||name.equals("next"))&&getLayoutDirection()==android.view.View.LAYOUT_DIRECTION_RTL){canvas.translate(24,0);canvas.scale(-1,1);}paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
  switch(name){
   case "menu":line(canvas,4,6,20,6);line(canvas,4,12,20,12);line(canvas,4,18,20,18);break;
   case "previous":case "back":path(canvas,15,5,8,12,15,19);break;
   case "next":path(canvas,9,5,16,12,9,19);break;
   case "star":case "starred":if(name.equals("starred"))paint.setStyle(Paint.Style.FILL);Path s=new Path();for(int i=0;i<10;i++){double angle=-Math.PI/2+i*Math.PI/5;float r=i%2==0?9:4.1f,x=12+(float)Math.cos(angle)*r,y=12+(float)Math.sin(angle)*r;if(i==0)s.moveTo(x,y);else s.lineTo(x,y);}s.close();canvas.drawPath(s,paint);break;
   case "read":canvas.drawCircle(12,12,8,paint);path(canvas,8,12,11,15,16,9);break;
   case "unread":canvas.drawCircle(12,12,8,paint);paint.setStyle(Paint.Style.FILL);canvas.drawCircle(12,12,2.5f,paint);break;
   case "share":canvas.drawCircle(18,5,2.5f,paint);canvas.drawCircle(6,12,2.5f,paint);canvas.drawCircle(18,19,2.5f,paint);line(canvas,8,11,16,6);line(canvas,8,13,16,18);break;
   case "search":canvas.drawCircle(10,10,6,paint);line(canvas,15,15,21,21);break;
   case "refresh":canvas.drawArc(4,4,20,20,40,285,false,paint);path(canvas,16,3,20,4,20,8);break;
   case "more":paint.setStyle(Paint.Style.FILL);for(int y:new int[]{5,12,19})canvas.drawCircle(12,y,1.8f,paint);break;
   case "minus":case "plus":paint.setStyle(Paint.Style.FILL);paint.setTextSize(17);paint.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));canvas.drawText("A",1,18,paint);paint.setStyle(Paint.Style.STROKE);line(canvas,16,12,23,12);if(name.equals("plus"))line(canvas,19.5f,8.5f,19.5f,15.5f);break;
   case "add":line(canvas,12,4,12,20);line(canvas,4,12,20,12);break;
   case "close":line(canvas,5,5,19,19);line(canvas,19,5,5,19);break;
   case "open":canvas.drawRect(4,10,14,20,paint);path(canvas,12,4,20,4,20,12);line(canvas,10,14,20,4);break;
   case "settings":canvas.drawCircle(12,12,7,paint);canvas.drawCircle(12,12,2.5f,paint);for(int i=0;i<8;i++){double a=i*Math.PI/4;line(canvas,12+(float)Math.cos(a)*8,12+(float)Math.sin(a)*8,12+(float)Math.cos(a)*10,12+(float)Math.sin(a)*10);}break;
   case "undo":path(canvas,8,4,3,9,8,14);line(canvas,3,9,14,9);canvas.drawArc(9,9,21,21,-90,215,false,paint);break;
   default:canvas.drawRect(4,4,20,20,paint);line(canvas,8,9,16,9);line(canvas,8,14,16,14);
  }canvas.restore();
 }
 private void line(Canvas c,float a,float b,float x,float y){c.drawLine(a,b,x,y,paint);}
 private void path(Canvas c,float...v){Path p=new Path();p.moveTo(v[0],v[1]);for(int i=2;i<v.length;i+=2)p.lineTo(v[i],v[i+1]);c.drawPath(p,paint);}
 public void setAlpha(int a){paint.setAlpha(a);}public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
