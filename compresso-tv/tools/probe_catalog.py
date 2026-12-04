import json, pathlib, subprocess, sys
from urllib.parse import urlsplit
from concurrent.futures import ThreadPoolExecutor
ROOT=pathlib.Path(__file__).resolve().parents[1]
def eligible(streams, lang):
    codes={"EN":{"en","eng"},"ES":{"es","spa"}}
    return any(s.get("codec_type")=="video" and s.get("width",0)>=1280 and s.get("height",0)>=720 and s.get("field_order")=="progressive" for s in streams) and any(s.get("codec_type")=="audio" and s.get("tags",{}).get("language","").lower() in codes.get(lang,set()) for s in streams)
def has_audio_and_video(streams):
    types={stream.get("codec_type") for stream in streams}
    return {"audio", "video"} <= types

def probe(item):
    out=dict(item,enabled=False)
    url = urlsplit(item["url"])
    if url.scheme != "https" or not url.hostname or url.username or url.password:
        return dict(out, validation="invalid public media URL")
    try:
        raw=subprocess.check_output(["ffprobe","-v","error","-protocol_whitelist","https,tls,tcp,crypto,httpproxy","-rw_timeout","8000000","-show_streams","-of","json",item["url"]],timeout=30)
        streams=json.loads(raw)["streams"]
        out["enabled"]=has_audio_and_video(streams)
        if eligible(streams,item["lang"]):
            out["validation"]="pass"
        elif out["enabled"]:
            out["validation"]="audio/video detected; progressive HD or audio language not verified"
        else:
            out["validation"]="missing audio or video"
    except (subprocess.SubprocessError,ValueError,KeyError) as e:
        out["validation"]=type(e).__name__
    return out
if __name__=="__main__":
    items=json.loads((ROOT/"catalog/public-candidates.json").read_text())
    with ThreadPoolExecutor(max_workers=4) as pool: result=list(pool.map(probe,items))
    dest=pathlib.Path(sys.argv[1]); dest.parent.mkdir(parents=True,exist_ok=True)
    dest.write_text(json.dumps(result,ensure_ascii=False,indent=2))
    for i in result: print(i["id"],i["validation"])
