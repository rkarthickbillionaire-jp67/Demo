package jp.ichan.folio
import android.graphics.*
import android.view.*
import android.widget.*
import android.text.*
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.*

fun picture(zip:ZipFile,path:String,limit:Int):Bitmap?=runCatching{
 val entry=zip.getEntry(path)?:return null
 if(entry.size !in 1..25000000)return null
 val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
 zip.getInputStream(entry).use{BitmapFactory.decodeStream(it,null,opts)}
 opts.inJustDecodeBounds=false
 while(max(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>limit)opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
 zip.getInputStream(entry).use{BitmapFactory.decodeStream(it,null,opts)}
}.getOrNull()

fun slide(doc:Preview,z:ZipFile):Bitmap{
 val w=1600f
 val h=min(2400f,w/doc.ratio)
 val b=Bitmap.createBitmap(w.toInt(),h.toInt(),Bitmap.Config.ARGB_8888)
 val c=Canvas(b);c.drawColor(Color.WHITE)
 val title=doc.parts.any{it.title}
 val body=doc.parts.count{!it.title&&it.w<=0}.coerceAtLeast(1)
 var line=0
 for(p in doc.parts.take(400)){
 val positioned=p.w>0&&p.h>0&&p.x.isFinite()&&p.y.isFinite()
 val x=if(positioned)p.x*w else w*.055f
 val y=if(positioned)p.y*h else if(p.title)h*.05f else h*((if(title).24f else .08f)+line++*.68f/body)
 val width=if(positioned)(p.w*w).coerceIn(8f,w*2) else w*.89f
 val height=if(positioned)(p.h*h).coerceIn(8f,h*2) else if(p.title)h*.17f else h*.68f/body
 if(p.picture!="")picture(z,p.picture,1600)?.let{c.drawBitmap(it,null,RectF(x,y,x+width,y+height),Paint(Paint.FILTER_BITMAP_FLAG));it.recycle()}
 if(p.text.isBlank())continue
 val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(23,40,69);textSize=if(p.title)68f else 43f;isFakeBoldText=p.title}
 val text=p.text.take(16000)
 fun layout()=StaticLayout.Builder.obtain(text,0,text.length,paint,width.toInt()).setIncludePad(false).build()
 var l=layout()
 while(l.height>height&&paint.textSize>16){paint.textSize*=.85f;l=layout()}
 c.save();c.translate(x,y);c.clipRect(0f,0f,width,height);l.draw(c);c.restore()
 }
 return b
}

fun Main.document(file:File,d:Preview,zoom:Float):View{
 val list=ListView(this).apply{divider=null;setBackgroundColor(paper)}
 list.adapter=object:BaseAdapter(){
 override fun getCount()=d.parts.size
 override fun getItem(i:Int)=d.parts[i]
 override fun getItemId(i:Int)=i.toLong()
 override fun getView(i:Int,reused:View?,parent:ViewGroup):View{
 val part=d.parts[i]
 if(part.picture!=""){
 val image=ImageView(this@document).apply{adjustViewBounds=true;minimumHeight=dp(72);contentDescription="Document image";setPadding(dp(14),0,dp(14),0)}
 work.execute{val bitmap=runCatching{ZipFile(file).use{picture(it,part.picture,1200)}}.getOrNull()
 runOnUiThread{if(!isDestroyed&&bitmap!=null)image.setImageBitmap(bitmap)}}
 return image
 }
 return label(part.text,16,if(part.title)blue else ink,part.title).apply{
 textSize=zoom*(if(part.title)23f else 16f);setLineSpacing(dp(4).toFloat(),1f)
 setPadding(dp(20),dp(7),dp(20),dp(7));setTextIsSelectable(true)
 }
 }
 }
 return list
}
fun columnName(index:Int):String{
 var n=index;var s=""
 while(n>0){n--;s=('A'+n%26)+s;n/=26}
 return s
}
fun Main.grid(d:Preview,z:Float):View{
 val cols=d.rows.values.flatMap{it.keys}.distinct().sorted()
 val columns=if((cols.lastOrNull()?:0)<=128)(1..(cols.lastOrNull()?:1)).toList() else cols
 val ids=d.rows.keys.sorted()
 val rows=if((ids.lastOrNull()?:0)<=10000)(1..(ids.lastOrNull()?:1)).toList() else ids
 val cw=(dp(146)*z).toInt();val rh=(dp(46)*z).toInt();val gutter=dp(58)
 val canvasView=object:View(this){
 val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{textSize=dp(14)*z}
 override fun onDraw(c:Canvas){
 val r=c.clipBounds
 c.drawColor(bg)
 for(y in max(0,r.top/rh)..min(rows.size,r.bottom/rh)){
 val row=rows.getOrNull(y-1)
 for(x in max(0,(r.left-gutter)/cw)..min(columns.size,1+r.right/cw)){
 val col=columns.getOrNull(x-1)
 val start=if(x==0)0f else (gutter+(x-1)*cw).toFloat()
 val top=(y*rh).toFloat()
 val end=if(x==0)gutter.toFloat() else start+cw
 val head=x==0||y==0
 paint.color=if(head)accent else paper
 c.drawRect(start,top,end-2,top+rh-2,paint)
 paint.color=if(head)Color.WHITE else ink
 val value=when{row==null->columnName(col?:0);col==null->row.toString();else->d.rows[row]?.get(col).orEmpty()}
 c.save();c.clipRect(start,top,end-4,top+rh);c.drawText(value.take(128),start+dp(7),top+rh*.61f,paint);c.restore()
 }
 }
 }
 override fun performClick():Boolean{super.performClick();return true}
 override fun onTouchEvent(e:MotionEvent):Boolean{
 if(e.action==MotionEvent.ACTION_UP){
 performClick()
 val row=rows.getOrNull(e.y.toInt()/rh-1)
 val col=columns.getOrNull(floor((e.x-gutter)/cw).toInt())
 if(row!=null&&col!=null)d.rows[row]?.get(col)?.let{android.app.AlertDialog.Builder(context).setTitle(columnName(col)+row).setMessage(it).setPositiveButton("Close",null).show()}
 }
 return true
 }
 }
 return ScrollView(this).apply{addView(HorizontalScrollView(context).apply{addView(canvasView,gutter+columns.size*cw,(rows.size+1)*rh)})}
}
