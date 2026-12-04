import json,urllib.request,hashlib,time
expected={'passenger': {'versionCode': 31, 'versionName': '1.1.29-experience', 'downloadPath': '/download-passenger.apk', 'sha256': '053476ac429c24691bb890523aedadf1d9b04c7c30e31be325c9b19b9cb78486', 'bytes': 42707013, 'notes': '优化预约叫车、切城、订单返回、费用明细及手动检查更新。', 'forceUpdate': False}, 'driver': {'versionCode': 35, 'versionName': '0.3.32-cloud', 'downloadPath': '/download.apk', 'sha256': '89ac4d3d9b038d86a8aea37d5b5deefe0d9c12d51894cad4620c0142c9780a8b', 'bytes': 115553518, 'notes': '优化夜间显示、订单和钱包交互，修复尾号输入并保护竞价预估会话。', 'forceUpdate': False}}
base="https://yijiexing-demo.hbzjhs.xyz"
proof={"sourceSha":"3a0ce8240f140253d2b45e460a9aff5b419e12e4","tlsVerified":True,"downloads":{}}
def open_url(path):
 return urllib.request.urlopen(urllib.request.Request((path if path.startswith("https://") else base+path),headers={"Cache-Control":"no-cache"}),timeout=90)
with open_url("/download-manifest.json") as r:
 actual=json.load(r);assert actual==expected
 proof["manifest"]={"http":r.status,"cacheControl":r.headers.get("Cache-Control"),"url":base+"/download-manifest.json"}
 assert "no-store" in proof["manifest"]["cacheControl"]
for role in ["passenger","driver"]:
 entry=actual[role];digest=hashlib.sha256();size=0;start=time.time()
 with open_url(entry["downloadPath"]) as r:
  assert r.status==200
  while True:
   chunk=r.read(1024*1024)
   if not chunk:break
   digest.update(chunk);size+=len(chunk)
 assert digest.hexdigest()==entry["sha256"] and size==entry["bytes"]
 proof["downloads"][role]={"http":200,"fullDownload":True,"bytes":size,"sha256":digest.hexdigest(),"versionCode":entry["versionCode"],"url":base+entry["downloadPath"],"seconds":round(time.time()-start,2)}
for name,path in [("health","/health"),("admin","https://demo-admin.hbzjhs.xyz/")]:
 with open_url(path) as r:proof[name+"Http"]=r.status
proof["status"]="PASS"
open("/workspace/public-readback.json","w").write(json.dumps(proof,indent=2))
print(json.dumps(proof),flush=True)
