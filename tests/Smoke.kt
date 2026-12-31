package jp.ichan.folio.tests
import android.app.*
import android.os.*
import android.content.*
import android.view.*
import android.widget.*
import jp.ichan.folio.*
import java.io.File
import java.util.UUID
class Smoke:Instrumentation(){
 override fun onCreate(args:Bundle?){super.onCreate(args);start()}
 fun walk(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{walk(v.getChildAt(it))} else emptyList()
 override fun onStart(){
 val result=Bundle()
 try{
 val main=startActivitySync(Intent(targetContext,Main::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as Main
 for(ext in listOf("pptx","xlsx","docx","pdf")){
 val id=UUID.randomUUID().toString()
 context.assets.open("sample.$ext").use{input->File(main.filesDir,id).outputStream().use{input.copyTo(it)}}
 val uri=Item(id,"unnamed","","",0).uri()
 runOnMainSync{main.importFiles(listOf(uri))}
 var passed=false
 for(n in 1..60){
 Thread.sleep(200)
 runOnMainSync{
 val views=walk(main.root)
 passed=main.current?.ext==ext&&when(ext){
 "pptx","pdf"->views.filterIsInstance<ImageView>().any{it.drawable!=null&&it.width>0}
 "docx"->views.filterIsInstance<TextView>().any{it.text.contains("Folio document")}
 else->views.filterIsInstance<TextView>().any{it.text.startsWith("Data") }&&views.any{it is HorizontalScrollView}
 }
 }
 if(passed)break
 }
 check(passed){"Failed to display $ext"}
 result.putString(ext,"displayed")
 runOnMainSync{main.home()}
 }
 finish(Activity.RESULT_OK,result)
 }catch(t:Throwable){result.putString("failure",t.stackTraceToString());finish(Activity.RESULT_CANCELED,result)}
 }
}
