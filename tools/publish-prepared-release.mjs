import fs from 'node:fs/promises';
const repo = process.env.GH_REPOSITORY;
const tag = 'v1.12.0-custom';
const target = '9c6f1c700ef4f4fd4b381a192fdbb5f4c0cc6fe5';
const title = 'NeoXR Enhanced 1.12.0-custom';
const dir = 'release-assets/1.12.0';
const headers = {Authorization: 'Bearer '+process.env.GH_TOKEN, Accept: 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28'};
async function api(path, method='GET', value) {
  const response = await fetch('https://api.github.com/repos/'+repo+path,{method,headers:{...headers,'Content-Type':'application/json'},body:value===undefined?undefined:JSON.stringify(value)});
  if(!response.ok) throw new Error(method+' '+path+' returned '+response.status+': '+await response.text());
  return response.status===204?null:response.json();
}
const body = (await fs.readFile(dir+'/NeoXR-1.12.0-custom-release-notes.md','utf8')).replace('[GPL-3.0](LICENSE)','[GPL-3.0](https://github.com/'+repo+'/blob/'+target+'/LICENSE)');
const releases = await api('/releases?per_page=100');
let release = releases.find(r=>r.tag_name===tag || (r.draft && r.name===title));
if(release && !release.draft) throw new Error('Release is already public; inspect it before rerunning.');
release = release ? await api('/releases/'+release.id,'PATCH',{tag_name:tag,target_commitish:target,name:title,body}) : await api('/releases','POST',{tag_name:tag,target_commitish:target,name:title,body,draft:true,prerelease:false});
const files = ['NeoXR-1.12.0-custom.apk','NeoXR-1.12.0-custom-source.zip','NeoXR-1.12.0-custom-README.txt','NeoXR-1.12.0-custom-release-notes.md','NeoXR-1.12.0-custom.sha256'];
const assets = await api('/releases/'+release.id+'/assets');
for(const name of files) {
  const bytes = await fs.readFile(dir+'/'+name);
  const old = assets.find(a=>a.name===name);
  if(old) {
    if(old.size!==bytes.length || old.state!=='uploaded') throw new Error('Unexpected existing asset: '+name);
    console.log('Already uploaded: '+name);
    continue;
  }
  const url = release.upload_url.replace(/\{.*$/,'')+'?name='+encodeURIComponent(name);
  const result = await fetch(url,{method:'POST',headers:{...headers,'Content-Type':'application/octet-stream'},body:bytes});
  if(!result.ok) throw new Error('Upload failed for '+name+': '+result.status+' '+await result.text());
  const uploaded = await result.json();
  if(uploaded.size!==bytes.length || uploaded.state!=='uploaded') throw new Error('Incomplete upload: '+name);
  console.log('Uploaded '+name+' ('+uploaded.size+' bytes)');
}
const published = await api('/releases/'+release.id,'PATCH',{draft:false,prerelease:false,make_latest:'true'});
console.log('Published: '+published.html_url);



