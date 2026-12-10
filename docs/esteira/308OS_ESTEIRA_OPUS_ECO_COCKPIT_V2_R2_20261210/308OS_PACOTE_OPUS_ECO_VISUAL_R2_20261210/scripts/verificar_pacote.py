#!/usr/bin/env python3
"""Verifica INTEGRIDADE deste pacote de instrucoes, nao testa o app 308OS."""
from pathlib import Path
import csv
import io
import json
import hashlib

ROOT = Path(__file__).resolve().parents[1]
REQ = [
    'LEIA_PRIMEIRO.md', '00_INICIO_OPUS.md', '00_PARTIDA_E_BASE_GIT.md',
    '01_AUDITORIA_REPO_GAPS.md', '02_PRODUTO_DADOS_ANALYTICS_E_ECO.md',
    '03_DESIGN_VISUAL_E_NAVEGACAO.md', '04_EXPORTACAO_SIMULACAO_E_FUNCOES.md',
    '05_REGRESSOES_E_PRIORIDADES.md', '08_ORQUESTRACAO_GIT_MODELOS.md',
    '09_TESTES_GATES_EVIDENCIAS.md', '10_ENTREGA_CONTINUIDADE.md',
    *('agentes/AGENTE_' + s + '.md' for s in [
        'A_ANALYTICS_ECO_CORE', 'B_CSV_PRECO', 'C_BARRAS_DIARIAS',
        'D_HOME_DESIGN', 'E_TELAS_SECUNDARIAS', 'F_CMD02_FACTS',
        'G_HAIKU_QA', 'H_FIXTURES_AVD',
    ]),
    'modelos/TAREFAS_R2.csv', 'modelos/GATES_R2_TEMPLATE.json',
    'modelos/RELATORIO_FINAL_R2.md', 'modelos/BASE_AUDITADA.json',
    'fixtures/semana_eco_sintetica.csv', 'fixtures/esperado_semana_eco.json',
]
BASE = '028eeab548e25737bcb5ff691a912f79da38a029'


def run():
    missing = [x for x in REQ if not (ROOT / x).is_file()]
    assert not missing, f'faltam arquivos: {missing}'
    md = list(ROOT.rglob('*.md'))
    assert all(len(p.read_text(encoding='utf-8')) > 100 for p in md), 'md vazio/pequeno'
    assert BASE in (ROOT / 'LEIA_PRIMEIRO.md').read_text(encoding='utf-8')
    base = json.loads((ROOT / 'modelos/BASE_AUDITADA.json').read_text(encoding='utf-8'))
    assert base['sha'] == BASE
    gates = json.loads((ROOT / 'modelos/GATES_R2_TEMPLATE.json').read_text(encoding='utf-8'))
    assert len(gates['gates']) == 13
    assert {i['id'] for i in gates['gates']} == {f'R{i:02}' for i in range(13)}
    assert all(i['status'] == 'PENDENTE' for i in gates['gates'])
    with (ROOT / 'modelos/TAREFAS_R2.csv').open(encoding='utf-8', newline='') as f:
        tasks = list(csv.DictReader(f, delimiter=';'))
    assert len(tasks) >= 9
    assert all(x['modelo'] in {'Opus', 'Sonnet', 'Haiku'} for x in tasks)
    with (ROOT / 'fixtures/semana_eco_sintetica.csv').open(encoding='utf-8', newline='') as f:
        data = list(csv.DictReader(f, delimiter=';'))
    assert len(data) == 6 and -4 not in {int(r['day_offset']) for r in data}
    km = sum(float(r['km_cobertos']) for r in data)
    liters = sum(float(r['litros_validos']) for r in data)
    exp = json.loads((ROOT / 'fixtures/esperado_semana_eco.json').read_text(encoding='utf-8'))
    assert abs(km-exp['km']) < 1e-8
    assert abs(liters-exp['litros']) < 1e-8
    assert abs(100*liters/km-exp['l100']) < 1e-8
    for case in exp['cases']:
        delta = 100*(case['current_l100']/(100*liters/km)-1)
        state = 'ECO_PLUS' if delta <= -5 else 'NORMAL' if delta <= 5 else 'ALTO_CONSUMO'
        assert case['expected_state'] == state, case
    # verifica a presença dos arquivos e hashes; não atesta compatibilidade do app Android
    manifest = ROOT/'modelos/MANIFESTO_ARQUIVOS_SHA256.json'
    if manifest.exists():
        man=json.loads(manifest.read_text(encoding='utf-8'))
        for rel, hashval in man['arquivos'].items():
            if rel in ('modelos/MANIFESTO_ARQUIVOS_SHA256.json',):
                continue
            p=ROOT/rel
            assert p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==hashval, rel
    print(f'PACOTE OK: {len(REQ)} obrigatorios, {len(tasks)} tarefas, {len(gates["gates"])} gates, {len(md)} MDs; fixture ECO validada.')


if __name__ == '__main__':
    run()
