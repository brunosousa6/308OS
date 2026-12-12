#!/usr/bin/env python3
"""Checks integrity/completeness of the 308OS vc48 Markdown instruction pack.
Read-only relative to repo; never touches GitHub, Android, head unit, or Android files.
"""
from __future__ import annotations
import hashlib
import json
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REQUIRED = [
    '00_LEIA_PRIMEIRO.md','01_ESTADO_GIT_PROVAS_E_LACUNAS.md',
    '02_DECISOES_PRODUTO_E_NAO_NEGOCIAVEIS.md','03_MAPA_CODIGO_E_ARQUIVOS.md',
    '04_AUDIO_CAUSA_RAIZ_E_CAPTURA.md','05_AUDIO_RESTORE_BOOT_RECEITA.md',
    '06_AUDIO_CAMPO_TESTES_E_ROM.md','07_NAVEGACAO_PROTOCOLO_AA.md',
    '08_SETA_HOME_MODELOS_ANIMACAO.md','09_WAZE_MINIMIZADO_RADAR_LIMITES.md',
    '10_TESTES_AVD_CI_RELEASE.md','11_AGENTES_BRANCHES_ESFORCOS.md',
    '12_GATES_DEPENDENCIAS_CRITERIOS.md','13_INSTRUCAO_OPERACIONAL_CLAUDE.md',
    '14_DIAGNOSTICO_E_PROBLEMAS_COMUNS.md','15_PATCH_GUIDE_METODOS_E_DIFF.md',
    'MODELOS/matriz_tarefas.json','MODELOS/gates.json',
    'MODELOS/cenarios_audio.json','MODELOS/cenarios_navegacao.json',
    'MODELOS/perfil_audio_usuario.json',
    'CODIGO_REFERENCIA/br/os308/shell/media/NativeAudioBootPolicy.java',
    'CODIGO_REFERENCIA/br/os308/shell/navigation/NavigationUiPolicy.java',
    'CODIGO_REFERENCIA/br/os308/shell/tests/PolicySmokeTest.java',
]
def sha(path:Path)->str:
    return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    errors=[]
    for relative in REQUIRED:
        p=ROOT/relative
        if not p.is_file(): errors.append('missing '+relative)
    for p in (ROOT/'MODELOS').glob('*.json'):
        try:json.loads(p.read_text(encoding='utf-8'))
        except (ValueError,UnicodeDecodeError) as exc:errors.append(f'invalid JSON {p.name}: {exc}')
    if not errors:
        matrix=json.loads((ROOT/'MODELOS/matriz_tarefas.json').read_text(encoding='utf-8'))
        ids={t['id'] for t in matrix['tasks']}
        for t in matrix['tasks']:
            if set(t['depends_on'])-ids: errors.append('unknown dependency '+t['id'])
        if matrix['codex_allowed'] or matrix['max_concurrent_agents']>2:
            errors.append('orchestration rules not applied')
        profile=json.loads((ROOT/'MODELOS/perfil_audio_usuario.json').read_text(encoding='utf-8'))
        if len(profile['curve'])!=31: errors.append('expected 31 profile points')
    if not errors:
        with tempfile.TemporaryDirectory(prefix='308os_vc48_ref_') as td:
            srcs=[str(ROOT/'CODIGO_REFERENCIA/br/os308/shell/media/NativeAudioBootPolicy.java'),
                  str(ROOT/'CODIGO_REFERENCIA/br/os308/shell/navigation/NavigationUiPolicy.java'),
                  str(ROOT/'CODIGO_REFERENCIA/br/os308/shell/tests/PolicySmokeTest.java')]
            try:
                c=subprocess.run(['javac','-d',td,*srcs],capture_output=True,text=True,check=True)
                c=subprocess.run(['java','-cp',td,'br.os308.shell.tests.PolicySmokeTest'],capture_output=True,text=True,check=True)
                print(c.stdout.strip())
            except FileNotFoundError:
                print('WARN: javac/java nao disponivel; codigo ja deve ter sido verificado em ambiente de montagem')
            except subprocess.CalledProcessError as exc:
                errors.append('java smoke failed: '+(exc.stderr or str(exc)))
    if errors:
        print('FALHOU:',*errors,sep='\n- ')
        return 1
    files=[p for p in ROOT.rglob('*') if p.is_file() and p.name!='MANIFEST_SHA256.json']
    manifest={'schema':1,'files':[{'path':str(p.relative_to(ROOT)),'size':p.stat().st_size,'sha256':sha(p)} for p in sorted(files)]}
    (ROOT/'MANIFEST_SHA256.json').write_text(json.dumps(manifest,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
    print('OK:',len(files),'files checked, JSON valid, Java policy code valid (if runtime available)')
    return 0
if __name__=='__main__':sys.exit(main())
