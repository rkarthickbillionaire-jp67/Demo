from docx import Document
from pptx import Presentation
from pptx.util import Inches
from openpyxl import Workbook
from reportlab.pdfgen.canvas import Canvas
from PIL import Image
Image.new('RGB',(100,100),'blue').save('build/test.png')
d=Document()
d.add_heading('Folio document',0)
d.add_paragraph('தமிழ் & English')
d.add_picture('build/test.png')
d.add_table(1,1).cell(0,0).text='Table value'
d.save('build/sample.docx')
p=Presentation()
for s in ('First','Second'):
 a=p.slides.add_slide(p.slide_layouts[5]);a.shapes.title.text=s
 a.shapes.add_picture('build/test.png',Inches(2),Inches(3))
p.slides._sldIdLst.insert(0,p.slides._sldIdLst[1])
p.save('build/sample.pptx')
w=Workbook()
a=w.active;a.title='Data';a['B5']='தமிழ்';a['D5']=42;a['A7']='=SUM(D5:D6)'
w.create_sheet('Notes')['A1']='Hello'
w.save('build/sample.xlsx')
c=Canvas('build/sample.pdf')
for i in range(2):c.drawString(100,500,'Folio PDF '+str(i));c.showPage()
c.save()
