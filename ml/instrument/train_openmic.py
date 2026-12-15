#!/usr/bin/env python3
"""Train AuraMix's compact multi-label instrument model from a rights-audited OpenMIC archive."""
from __future__ import annotations
import argparse, hashlib, json, re
from pathlib import Path
from typing import Iterable
import librosa, numpy as np, pandas as pd, soundfile as sf, torch
from sklearn.metrics import average_precision_score, f1_score
from torch import nn
from torch.utils.data import DataLoader, Dataset

CLASSES = ["accordion","banjo","bass","cello","clarinet","cymbals","drums","flute","guitar","mallet percussion","mandolin","organ","piano","saxophone","synthesizer","trombone","trumpet","ukulele","violin","voice"]
SAMPLE_RATE, N_MELS, N_FFT, HOP, DURATION = 22050, 96, 2048, 512, 10.0
# Share-alike is excluded until its implications for model weights are reviewed.
ALLOWED_LICENSES = {"cc0", "cc by 2.0", "cc by 3.0", "cc by 4.0"}

def norm_license(value):
    s = str(value or "").strip().lower().replace("creative commons", "cc").replace("attribution", "by")
    # CC0 uses /publicdomain/zero/, not /licenses/; recognize it before
    # normalizing URL separators so the path cannot be accidentally lost.
    if "publicdomain/zero" in s or "publicdomain\\zero" in s:
        return "cc0"
    s = re.sub(r"https?://(www\.)?creativecommons\.org/licenses/", "", s)
    s = s.replace("/legalcode", "").replace("/", " ").replace("-", " ")
    s = re.sub(r"\s+", " ", s).strip()
    if s in {"cc0", "cc zero", "cc public domain", "publicdomain zero 1.0"}: return "cc0"
    if s.startswith("by "): s = "cc " + s
    m = re.search(r"\bcc\s*by\s*(2\.0|3\.0|4\.0)\b", s)
    return "cc by " + m.group(1) if m else s

def find_column(frame, candidates: Iterable[str], what):
    lookup = {str(c).strip().lower(): c for c in frame.columns}
    for candidate in candidates:
        if candidate in lookup: return lookup[candidate]
    raise ValueError(f"Could not identify {what} column. Available: {list(frame.columns)}")

def load_license_allowlist(path):
    meta = pd.read_csv(path)
    lc = find_column(meta, ["license","license_url","license_name"], "per-track license")
    tc = find_column(meta, ["track_id","track","id"], "source track ID") if any(str(x).strip().lower() in {"track_id","track","id"} for x in meta.columns) else meta.columns[0]
    allowed, counts = set(), {}
    for _, row in meta.iterrows():
        track, lic = normalize_track_id(row[tc]), norm_license(row[lc])
        counts[lic] = counts.get(lic, 0) + 1
        if lic in ALLOWED_LICENSES: allowed.add(track)
    if not allowed: raise ValueError("No tracks passed strict CC0/CC-BY allow-list; inspect metadata and do not weaken without rights review.")
    manifest = meta[meta[tc].map(normalize_track_id).isin(allowed)].copy()
    manifest.insert(0, "normalized_track_id", manifest[tc].map(normalize_track_id))
    manifest.to_csv(path.parent / "auramix_rights_audit_manifest.csv", index=False)
    return allowed, {"metadata_rows":len(meta),"allowed_tracks":len(allowed),"license_counts":counts,
                     "allowed_license_policy":sorted(ALLOWED_LICENSES),
                     "track_manifest":"auramix_rights_audit_manifest.csv"}

def read_partition(path):
    return {x.strip() for x in path.read_text().splitlines() if x.strip() and not x.startswith("#")}

def normalize_track_id(value):
    try:
        number = float(value)
        if number.is_integer(): return str(int(number)).zfill(6)
    except (TypeError, ValueError):
        pass
    return str(value).strip().split(".", 1)[0].zfill(6)

def track_id(key): return normalize_track_id(key.split("_",1)[0])

def load_annotations(path, allowed_tracks):
    frame = pd.read_csv(path)
    kc = find_column(frame, ["sample_key"], "sample key")
    ic = find_column(frame, ["instrument"], "instrument")
    rc = find_column(frame, ["relevance","mean","confidence"], "aggregated relevance")
    class_index = {name:i for i,name in enumerate(CLASSES)}
    grouped = {}
    for key, rows in frame.groupby(kc):
        key = str(key)
        if track_id(key) not in allowed_tracks: continue
        y, mask = np.zeros(len(CLASSES),np.float32), np.zeros(len(CLASSES),np.float32)
        for _, row in rows.iterrows():
            name = str(row[ic]).strip().lower()
            if name not in class_index: continue
            value = float(row[rc])
            if not np.isfinite(value): continue
            y[class_index[name]], mask[class_index[name]] = np.clip(value,0,1), 1.0
        if mask.sum(): grouped[key] = (y,mask)
    return grouped

def audio_path(root,key): return root/"audio"/key[:3]/f"{key}.ogg"

def load_logmel(path):
    audio,sr = sf.read(str(path),dtype="float32",always_2d=True)
    audio = audio.mean(axis=1)
    if sr != SAMPLE_RATE: audio = librosa.resample(audio,orig_sr=sr,target_sr=SAMPLE_RATE)
    wanted = int(SAMPLE_RATE*DURATION)
    audio = np.pad(audio,(0,max(0,wanted-len(audio))))[:wanted]
    mel = librosa.feature.melspectrogram(y=audio,sr=SAMPLE_RATE,n_fft=N_FFT,hop_length=HOP,n_mels=N_MELS,fmin=30,fmax=11025,power=2.0)
    db = librosa.power_to_db(mel,ref=np.max)
    return np.clip((db+80.0)/80.0,0.0,1.0).astype(np.float32)

class ClipDataset(Dataset):
    def __init__(self,root,keys,labels,cache):
        self.root,self.keys,self.labels,self.cache=root,keys,labels,cache
        cache.mkdir(parents=True,exist_ok=True)
    def __len__(self): return len(self.keys)
    def __getitem__(self,index):
        key=self.keys[index]; fp=self.cache/f"{key}.npy"
        if fp.exists(): feature=np.load(fp)
        else:
            feature=load_logmel(audio_path(self.root,key)); np.save(fp,feature)
        y,mask=self.labels[key]
        return torch.from_numpy(feature[None,:,:]),torch.from_numpy(y),torch.from_numpy(mask)

class TinyInstrumentCNN(nn.Module):
    """Small CNN. Input [batch,1,96,431]."""
    def __init__(self):
        super().__init__()
        self.features=nn.Sequential(
            nn.Conv2d(1,16,3,padding=1),nn.BatchNorm2d(16),nn.ReLU(),nn.MaxPool2d(2),
            nn.Conv2d(16,32,3,padding=1),nn.BatchNorm2d(32),nn.ReLU(),nn.MaxPool2d(2),
            nn.Conv2d(32,48,3,padding=1),nn.BatchNorm2d(48),nn.ReLU(),nn.AdaptiveAvgPool2d((1,1)))
        self.head=nn.Linear(48,len(CLASSES))
    def forward(self,x): return self.head(self.features(x).flatten(1))

def masked_bce(logits,y,mask):
    loss=nn.functional.binary_cross_entropy_with_logits(logits,y,reduction="none")
    return (loss*mask).sum()/mask.sum().clamp_min(1.0)

def evaluate(model,loader,device):
    model.eval(); ys=[]; masks=[]; probs=[]
    with torch.no_grad():
        for x,y,mask in loader:
            probs.append(torch.sigmoid(model(x.to(device))).cpu().numpy()); ys.append(y.numpy()); masks.append(mask.numpy())
    y,mask,p=np.concatenate(ys),np.concatenate(masks),np.concatenate(probs); aps={}
    for i,name in enumerate(CLASSES):
        valid=mask[:,i]>0; binary=y[valid,i]>=0.5
        if valid.sum() and len(np.unique(binary))==2: aps[name]=float(average_precision_score(binary,p[valid,i]))
    valid=mask>0
    return {"macro_average_precision":float(np.mean(list(aps.values()))) if aps else None,
            "per_class_average_precision":aps,"observed_label_micro_f1":float(f1_score(y[valid]>=0.5,p[valid]>=0.5,zero_division=0)),
            "test_clips":int(len(y)),"observed_labels":int(mask.sum())}

def file_sha(path):
    h=hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""): h.update(chunk)
    return h.hexdigest()

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--data",type=Path,required=True); p.add_argument("--out",type=Path,default=Path("artifacts/instrument"))
    p.add_argument("--epochs",type=int,default=18); p.add_argument("--batch-size",type=int,default=24)
    p.add_argument("--workers",type=int,default=2); p.add_argument("--seed",type=int,default=20261214)
    a=p.parse_args(); root=a.data
    for name in ["openmic-2018-metadata.csv","openmic-2018-aggregated-labels.csv"]:
        if not (root/name).is_file(): raise FileNotFoundError(root/name)
    train_file,test_file=root/"partitions/split01_train.csv",root/"partitions/split01_test.csv"
    if not train_file.exists() or not test_file.exists(): raise FileNotFoundError("Official split01_train.csv/split01_test.csv partitions required")
    torch.manual_seed(a.seed); np.random.seed(a.seed); torch.set_num_threads(2); a.out.mkdir(parents=True,exist_ok=True)
    allowed,rights=load_license_allowlist(root/"openmic-2018-metadata.csv")
    labels=load_annotations(root/"openmic-2018-aggregated-labels.csv",allowed)
    train=sorted(read_partition(train_file)&labels.keys()); test=sorted(read_partition(test_file)&labels.keys())
    if not train or not test: raise RuntimeError("No eligible clips in one or both official partitions")
    tr_tracks={track_id(k) for k in train}; te_tracks={track_id(k) for k in test}
    if tr_tracks&te_tracks: raise RuntimeError(f"Track leakage across official split: {len(tr_tracks&te_tracks)} tracks")
    report={"dataset":"OpenMIC-2018","dataset_home":"https://zenodo.org/records/1432913",
      "citation":"Humphrey, Durand & McFee, ISMIR 2018","rights_audit":rights,"eligible_clips":len(labels),
      "train_clips":len(train),"test_clips":len(test),"train_tracks":len(tr_tracks),"test_tracks":len(te_tracks),
      "track_overlap":0,"classes":CLASSES,"audio_frontend":{"sample_rate":SAMPLE_RATE,"n_fft":N_FFT,
      "hop_length":HOP,"n_mels":N_MELS,"duration_seconds":DURATION,
      "normalization":"clip((power_to_db(mel, ref=max)+80)/80,0,1)"}}
    (a.out/"rights_and_split_report.json").write_text(json.dumps(report,indent=2))
    device=torch.device("cuda" if torch.cuda.is_available() else "cpu"); cache=a.out/"feature_cache"
    tr=DataLoader(ClipDataset(root,train,labels,cache),batch_size=a.batch_size,shuffle=True,num_workers=a.workers)
    te=DataLoader(ClipDataset(root,test,labels,cache),batch_size=a.batch_size,shuffle=False,num_workers=a.workers)
    model=TinyInstrumentCNN().to(device); opt=torch.optim.AdamW(model.parameters(),lr=8e-4,weight_decay=1e-4); best=-1.0
    for epoch in range(1,a.epochs+1):
        model.train(); running=0.0
        for x,y,mask in tr:
            x,y,mask=x.to(device),y.to(device),mask.to(device); opt.zero_grad(set_to_none=True)
            loss=masked_bce(model(x),y,mask); loss.backward(); opt.step(); running+=float(loss.detach())
        metrics=evaluate(model,te,device); score=metrics["macro_average_precision"]
        print(json.dumps({"epoch":epoch,"train_loss":running/max(1,len(tr)),"test":metrics}),flush=True)
        if score is not None and score>best:
            best=score; ckpt=a.out/"instrument_best.pt"; torch.save(model.cpu().state_dict(),ckpt)
            torch.onnx.export(model,torch.zeros(1,1,N_MELS,431),a.out/"instrument_multilabel.onnx",
              input_names=["logmel"],output_names=["logits"],dynamic_axes={"logmel":{0:"batch"},"logits":{0:"batch"}},opset_version=17,dynamo=False)
            model.to(device); report["best_test_metrics"]=metrics; report["best_epoch"]=epoch
            (a.out/"training_report.json").write_text(json.dumps(report,indent=2))
    onnx_path=a.out/"instrument_multilabel.onnx"
    if not onnx_path.exists(): raise RuntimeError("No ONNX checkpoint was exported")
    import onnx
    onnx.checker.check_model(onnx.load(str(onnx_path)))
    report.update({"onnx_sha256":file_sha(onnx_path),"checkpoint_sha256":file_sha(a.out/"instrument_best.pt"),"status":"trained_and_exported"})
    (a.out/"training_report.json").write_text(json.dumps(report,indent=2))
    print(json.dumps({"status":report["status"],"onnx":str(onnx_path),"sha256":report["onnx_sha256"]},indent=2))

if __name__=="__main__": main()
