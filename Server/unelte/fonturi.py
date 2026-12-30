# Fontul facturilor: Inter (OFL), doar literele folosite în Europa, ca fișierul să rămână mic.
import base64, zlib, io, json
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.ttLib import newTable
D='/usr/share/fonts/opentype/inter/'
cp=list(range(0x20,0x7f))+list(range(0xa0,0x180))+[0x218,0x219,0x21a,0x21b,0x2013,0x2014,0x2018,0x2019,0x201a,0x201c,0x201d,0x201e,0x2022,0x2026,0x20ac,0x2116,0x2122,0x2212]
out={}
for k,n in (('r','Inter-Regular.otf'),('b','Inter-Bold.otf')):
    f=TTFont(D+n); o=subset.Options(); o.layout_features=[]; o.name_IDs=[]; o.hinting=False; o.notdef_outline=True; o.drop_tables+=['GSUB','GPOS','GDEF','STAT','DSIG','MVAR','kern','BASE','VORG']
    s=subset.Subsetter(o); s.populate(unicodes=cp); s.subset(f)
    ordine=f.getGlyphOrder(); gs=f.getGlyphSet(); gl={}
    for g in ordine:
        p=TTGlyphPen(None); gs[g].draw(Cu2QuPen(p,max_err=1.5,reverse_direction=True)); gl[g]=p.glyph()
    f['loca']=newTable('loca'); f['glyf']=t=newTable('glyf'); t.glyphOrder=ordine; t.glyphs=gl
    f['maxp'].tableVersion=0x10000
    for a in ('maxZones','maxTwilightPoints','maxStorage','maxFunctionDefs','maxInstructionDefs','maxStackElements','maxSizeOfInstructions'): setattr(f['maxp'],a,1 if a=='maxZones' else 0)
    for a in ('maxPoints','maxContours','maxCompositePoints','maxCompositeContours','maxComponentElements','maxComponentDepth'): setattr(f['maxp'],a,0)
    del f['CFF ']; f.sfntVersion='\0\1\0\0'; f['post'].formatType=3
    for g in ordine: 
        if hasattr(gl[g],'recalcBounds'): gl[g].recalcBounds(t)
    b=io.BytesIO(); f.save(b); b=b.getvalue(); f2=TTFont(io.BytesIO(b)); cm=f2.getBestCmap(); u=f2['head'].unitsPerEm; hm=f2['hmtx']; ix={g:i for i,g in enumerate(f2.getGlyphOrder())}
    out[k]={'lung':len(b),'g':{c:ix[cm[c]] for c in cp if c in cm},'w':{c:round(hm[cm[c]][0]*1000/u) for c in cp if c in cm},'sus':round(f2['hhea'].ascent*1000/u),'jos':round(f2['hhea'].descent*1000/u),'cap':round(getattr(f2['OS/2'],'sCapHeight',1490)*1000/u),'n':len(ix),'date':base64.b64encode(zlib.compress(b,9)).decode()}
    print(k,len(b),len(out[k]['date']),len(ix),[hex(c) for c in cp if c not in cm])
def m(o): return json.dumps(o,separators=(',',':'))
open(__import__('os').path.join(__import__('os').path.dirname(__file__),'../src/fonturi.js'),'w').write('// Făcut de o unealtă din fontul Inter (SIL Open Font License 1.1, https://rsms.me/inter). Doar literele folosite pe facturi.\n// g: numărul desenului pentru fiecare literă; w: lățimea ei, în miimi; date: fontul TrueType, comprimat.\nexport const FONTURI = '+m(out)+';\n')
