"""Rebuild search terms from TVmaze and Wikipedia public APIs (CC BY-SA 4.0).
Run at repository root with Python 3.11+. Pass a cache directory as first argument.
Do not use the index to infer entitlement or Netflix playback IDs.
"""
import json,sys,re,html,time,hashlib
from pathlib import Path
from urllib.request import Request,urlopen
cache=Path(sys.argv[1] if len(sys.argv)>1 else ".cache")
cache.mkdir(exist_ok=True)
def get(name,url):
    f=cache/name
    if not f.exists():
        time.sleep(1)
        f.write_bytes(urlopen(Request(url,headers={"User-Agent":"TVAI/0.5 (https://github.com/harunaturism-gif/tvai)"}),timeout=30).read())
    return json.loads(f.read_text())
shows={488:"Naruto Shippuden",495:"Naruto",169:"Breaking Bad",66:"The Big Bang Theory",2993:"Stranger Things",38963:"The Mandalorian",15299:"The Boys",1371:"Westworld",82:"Game of Thrones"}
def terms(s):
    return ' '.join(dict.fromkeys(re.findall(r"[a-z0-9]{3,}",html.unescape(re.sub('<[^>]*>',' ',s)).lower())))
with open('app/src/main/resources/events.tsv','w') as stream:
    for key,name in shows.items():
        eps=get('maze'+str(key),'https://api.tvmaze.com/shows/%d/episodes'%key)
        for i,e in enumerate(eps,1):
            if not e.get('number'):continue
            summary=e.get('summary') or ''
            if name=='Breaking Bad' and e['season']==4:
                # Add factual vocabulary from public episode articles where available.
                title=e['name'].replace(' ','_')+'_(Breaking_Bad)'
                path=cache/('wiki-'+title)
                from urllib.parse import quote
                if not path.exists():
                    get(path.name,'https://en.wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1&titles='+quote(title,safe='()')+'&format=json')
                if path.exists():
                    pages=json.loads(path.read_text())['query']['pages']
                    summary+=' '+next(iter(pages.values())).get('extract','')
            quotes = re.findall(r'["“]([^"”\n]{8,100})["”]',summary)
            fingerprints = [hashlib.sha256(' '.join(re.findall(r"[a-z0-9]+",q.lower())).encode()).hexdigest()[:24]
                            for q in quotes if len(q.split())>=4]
            print(name,i,e["season"],e["number"],e['name'],terms(summary),e['id'],','.join(fingerprints) or '-',sep='\t',file=stream)
