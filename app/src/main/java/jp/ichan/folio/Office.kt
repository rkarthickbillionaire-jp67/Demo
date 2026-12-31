package jp.ichan.folio
import java.io.File
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser as X
import org.xmlpull.v1.XmlPullParserFactory

fun detect(file:File,name:String):String {
 val head=ByteArray(1024)
 val n=file.inputStream().use{it.read(head)}
 require(n>0){"File is empty"}
 val kind=when {
 String(head,0,n,Charsets.ISO_8859_1).contains("%PDF-")->"pdf"
 head[0]==80.toByte()&&head[1]==75.toByte()->ZipFile(file).use{z->
 when{
 z.getEntry("word/document.xml")!=null->"docx"
 z.getEntry("ppt/presentation.xml")!=null->"pptx"
 z.getEntry("xl/workbook.xml")!=null->"xlsx"
 else->null
 }}
 else->null
 }
 return if(kind==null||name.endsWith(".$kind",true))name else "$name.$kind"
}
data class Part(var text:String="",var picture:String="",var x:Float=-1f,var y:Float=-1f,var w:Float=0f,var h:Float=0f,var title:Boolean=false)
class Preview {
 val parts=ArrayList<Part>()
 val rows=linkedMapOf<Int,MutableMap<Int,String>>()
 var note=""
 var ratio=16f/9
}
private fun X.attr(key:String):String {
 for(i in 0 until attributeCount)if(getAttributeName(i)==key)return getAttributeValue(i)
 return ""
}
class Office(file:File,val ext:String):java.io.Closeable {
 val zip=ZipFile(file)
 override fun close()=zip.close()
 val word=ext in listOf("docx","dotx","dotm","docm")
 val excel=ext in listOf("xlsx","xlsm","xltx","xltm")
 val slides= !word&&!excel&&ext!="ods"&&ext!="zip"
 val labels=ArrayList<String>()
 var width=12192000f
 var height=6858000f
 fun parse(path:String,action:(X,Int,String)->Unit){
 val entry=zip.getEntry(path)?:error("Missing document section")
 require(entry.size in 0..67108864){"Document section exceeds 64 MB"}
 zip.getInputStream(entry).buffered().use{stream->
 val p=XmlPullParserFactory.newInstance().apply{isNamespaceAware=true}.newPullParser()
 p.setInput(stream,null)
 while(true){
 val event=p.nextToken()
 if(event==X.END_DOCUMENT)break
 require(event!=X.DOCDECL){"Unsupported document declaration"}
 action(p,event,p.name?:"")
 }
 }
 }
 fun links(path:String):Map<String,String>{
 val base=path.substringBeforeLast('/')
 val rel="$base/_rels/"+path.substringAfterLast('/')+".rels"
 val result=HashMap<String,String>()
 if(zip.getEntry(rel)!=null)parse(rel){p,e,n->
 if(e==X.START_TAG&&n=="Relationship"&&p.attr("TargetMode")!="External"){
 val t=p.attr("Target")
 val parts=mutableListOf<String>()
 for(s in (if(t.startsWith('/'))t else "$base/$t").split('/'))when(s){
 "","."->Unit
 ".."->if(parts.isNotEmpty())parts.removeAt(parts.lastIndex)
 else->parts.add(s)
 }
 result[p.attr("Id")]=parts.joinToString("/")
 }
 }
 return result
 }
 val pages by lazy{
 when{
 word->listOf("word/document.xml")
 ext=="ods"->listOf("content.xml")
 ext=="zip"->listOf("")
 else->{
 val path=if(excel)"xl/workbook.xml" else "ppt/presentation.xml"
 val refs=links(path)
 val list=ArrayList<String>()
 parse(path){p,e,n->
 if(e==X.START_TAG){
 if(n=="sldSz"){width=p.attr("cx").toFloatOrNull()?:width;height=p.attr("cy").toFloatOrNull()?:height}
 if(n=="sldId"||n=="sheet"){
 val id=(0 until p.attributeCount).firstOrNull{p.getAttributeName(it)=="id"&&p.getAttributeNamespace(it).isNotEmpty()}
 val target=id?.let{refs[p.getAttributeValue(it)]}
 if(target!=null&&zip.getEntry(target)!=null){list.add(target);labels.add(if(excel)p.attr("name") else "Slide "+list.size)}
 }
 }
 }
 if(list.isEmpty())list.addAll(zip.entries().asSequence().map{it.name}.filter{it.matches(Regex("""(ppt/slides/slide|xl/worksheets/sheet)\d+\.xml"""))}.sortedBy{it.filter(Char::isDigit).toIntOrNull()?:0})
 list
 }
 }
 }
 val shared by lazy{
 val values=ArrayList<String>()
 if(zip.getEntry("xl/sharedStrings.xml")!=null){
 val buf=StringBuilder()
 var inside=false
 parse("xl/sharedStrings.xml"){p,e,n->
 if(n=="si"&&e==X.START_TAG)buf.clear()
 if(n=="t")inside=e==X.START_TAG
 if(inside&&e in X.TEXT..X.ENTITY_REF)buf.append(p.text?:"")
 if(n=="si"&&e==X.END_TAG){require(values.size<400000);values.add(buf.toString())}
 }
 }
 values
 }
 fun sheet(path:String):Preview{
 val doc=Preview()
 var row=0;var col=0;var type="";var field=""
 val buf=StringBuilder();val formula=StringBuilder()
 var cells=0
 parse(path){p,e,n->
 if(cells>=100000){doc.note="First 100,000 cells";return@parse}
 if(e==X.START_TAG)when(n){
 "row"->{row=p.attr("r").toIntOrNull()?:row+1;col=0}
 "c"->{
 val ref=p.attr("r").takeWhile{it in 'A'..'Z'}
 col=if(ref.isBlank())col+1 else ref.fold(0){a,b->a*26+(b-'A'+1)}
 type=p.attr("t");buf.clear();formula.clear()
 }
 "v","t","f"->field=n
 }
 if(e in X.TEXT..X.ENTITY_REF&&field.isNotEmpty())(if(field=="f")formula else buf).append(p.text?:"")
 if(e==X.END_TAG)when(n){
 "v","t","f"->field=""
 "c"->{
 var value=buf.toString()
 if(type=="s")value=shared.getOrNull(value.toIntOrNull()?:-1)?:value
 if(type=="b")value=if(value=="1")"TRUE" else "FALSE"
 if(value.isEmpty()&&formula.isNotEmpty())value="=$formula"
 if(value.isNotEmpty()&&row in 1..1048576&&col in 1..16384){doc.rows.getOrPut(row){linkedMapOf()}[col]=value;cells++}
 }
 }
 }
 return doc
 }
 fun read(i:Int):Preview{
 val path=pages[i]
 if(excel)return sheet(path)
 val doc=Preview()
 if(ext=="zip"){doc.parts.add(Part(zip.entries().asSequence().take(20000).joinToString("\n"){it.name}.take(1000000)));return doc}
 doc.ratio=(width/height).takeIf{it in .3f..4f}?:1.77f
 val refs=links(path)
 var part=Part()
 val str=StringBuilder()
 var inside=false;var transform=false
 fun flush(){
 part.text=str.toString().trim()
 if(part.text.isNotEmpty()||part.picture!="")doc.parts.add(part)
 str.clear();part=Part()
 }
 var length=0
 parse(path){p,e,n->
 if(length>1500000||doc.parts.size>=20000){doc.note="Preview shortened";return@parse}
 if(e==X.START_TAG)when(n){
 "t"->inside=true
 "br","line-break"->str.appendLine()
 "tab"->str.append("    ")
 "ph"->part.title=p.attr("type").contains("title",true)
 "pStyle"->part.title=p.attr("val").let{it.startsWith("Heading")||it=="Title"}
 "xfrm"->transform=true
 "off"->if(transform){part.x=(p.attr("x").toFloatOrNull()?:0f)/width;part.y=(p.attr("y").toFloatOrNull()?:0f)/height}
 "ext"->if(transform){part.w=(p.attr("cx").toFloatOrNull()?:0f)/width;part.h=(p.attr("cy").toFloatOrNull()?:0f)/height}
 "blip"->{val target=refs[p.attr("embed")];if(target!=null){if(word)flush();part.picture=target;if(word)flush()}}
 }
 if(e in X.TEXT..X.ENTITY_REF&&(inside||ext=="ods")){val s=p.text?:"";length+=s.length;str.append(s)}
 if(e==X.END_TAG)when(n){
 "t"->inside=false
 "xfrm"->transform=false
 "p"->if(slides)str.appendLine() else flush()
 "sp","pic","graphicFrame"->if(slides)flush()
 "tc","table-cell"->if(slides)str.append("   ")
 }
 }
 flush()
 return doc
 }
}
