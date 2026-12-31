package jp.ichan.folio
import java.io.File
import java.util.zip.ZipFile
import android.util.Xml
import org.xmlpull.v1.XmlPullParser as X

class Office(file:File, val ext:String):java.io.Closeable {
 val zip=ZipFile(file)
 override fun close()=zip.close()
 val names=zip.entries().asSequence().take(20000).map{it.name}.toList()
 val pages=when(ext){
 "docx","docm","dotx"->listOf("word/document.xml")
 "ods"->listOf("content.xml")
 else->names.filter{it.matches(Regex("""(ppt/slides/slide|xl/worksheets/sheet)\d+\.xml"""))}.sortedBy{it.filter(Char::isDigit).toIntOrNull()?:0}
 }
 fun parse(path:String, action:(X,Int,String)->Unit){
 val entry=zip.getEntry(path)?:error("Missing document data")
 require(entry.size in 0..16777216){"Document section is too large"}
 zip.getInputStream(entry).use{stream->
 val p=Xml.newPullParser()
 p.setFeature(X.FEATURE_PROCESS_DOCDECL,false)
 p.setInput(stream,null)
 while(true){
 val event=p.nextToken()
 if(event==X.END_DOCUMENT)break
 require(event!=X.DOCDECL)
 action(p,event,p.name?:"")
 }
 }
 }
 val shared by lazy {
 val strings=ArrayList<String>()
 if("xl/sharedStrings.xml" in names){
 val s=StringBuilder()
 var read=false
 parse("xl/sharedStrings.xml"){p,e,n->
 if(n=="si"&&e==X.START_TAG)s.clear()
 if(n=="t")read=e==X.START_TAG
 if(read&&e==X.TEXT)s.append(p.text)
 if(n=="si"&&e==X.END_TAG)strings.add(s.toString())
 }
 }
 strings
 }
 fun page(i:Int):String{
 if(ext=="zip")return names.joinToString("\n"){it+"    "+(zip.getEntry(it)?.size?:0)+" B"}.take(1500000)
 val out=StringBuilder()
 var field=""
 var type=""
 var column=0
 var inCell=false
 parse(pages[i]){p,e,n->
 require(out.length<2000000){"Preview is too large"}
 if(e==X.START_TAG)when(n){
 "c"->{
 inCell=true
 type=p.getAttributeValue(null,"t")?:""
 val target=p.getAttributeValue(null,"r")?.takeWhile{it in 'A'..'Z'}?.fold(0){a,b->a*26+(b-'A'+1)}?:column+1
 repeat((target-column-1).coerceIn(0,100)){out.append("    │    ")}
 column=target
 }
 "t","v"->field=n
 "br","line-break"->out.appendLine()
 "tab"->out.append("    ")
 }
 if(e==X.TEXT&&(field!=""||ext=="ods"&&!p.isWhitespace)){
 val value=p.text
 out.append(if(inCell&&type=="s"&&field=="v")shared.getOrNull(value.toIntOrNull()?:-1)?:value else value)
 }
 if(e==X.END_TAG)when(n){
 "t","v"->field=""
 "c","tc","table-cell"->{inCell=false;out.append("    │    ")}
 "row","tr","table-row"->{out.appendLine();column=0}
 "p"->if(ext!="ods")out.appendLine()
 }
 }
 return out.toString().trim().ifEmpty{"No readable text on this page."}
 }
}
