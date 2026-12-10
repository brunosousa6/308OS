# Portões de qualidade — ROM 0.5 pós-OBD estável

Aprovação é por **evidência verificável**: comando, return code, data, SHA e caminho. Um teste em AVD não prova ECU, XR829/GOC, CAN/MCU, áudio, ré ou recovery físico. A fotografia confirma nova conexão, mas não é teste de regressão da ROM 0.5.

| Gate | Estado exigido para candidato offline | Evidência específica | Resultado se falhar |
|---|---|---|---|
| G00 | PASSOU_OFFLINE | HEAD/branch, worktree, baseline de originais e ROM 0.4 com hashes | bloquear construção |
| G01 | PASSOU_OFFLINE | CI Python/Android/PowerShell verde no HEAD final; `CanProfile`/testes corretos | bloquear candidata |
| G02 | PASSOU_OFFLINE | regressão do bug `499126h`: monotônico e civil, jumps, reboot, dados sem tempo | bloquear candidata |
| G03 | PASSOU_OFFLINE | catalogação de PIDs anunciados e status por PID, fixtures reais quando existirem | bloquear promoção de indicadores |
| G04 | PASSOU_OFFLINE | fail-closed OBD e sessões ELM simuladas; sem regressão de reconexão | bloquear release |
| G05 | PASSOU_OFFLINE | consumo MAP/MAF com origem estimada e cobertura distinta de precisão, perfil conciliado ou alerta | bloquear estimativas não confiáveis |
| G06 | PASSOU_OFFLINE | viagens, ACC, duplicidade, reboot e SQLite testados em cópia | bloquear release |
| G07 | PASSOU_OFFLINE | Raise sem TX; 'sem quadro' preservado e replay real quando existir | bloquear promoção Raise |
| G08 | PASSOU_OFFLINE | som/mute/teclas/reverso: nenhum comando novo para MCU | bloquear release |
| G09 | PASSOU_AVD | 1024×600 API25, rotas/contraste e sem dados simulados rotulados reais | bloquear release |
| G10 | PASSOU_OFFLINE | vc>=35, signer medido, minSdk25, HOME/ABI, APK dentro da receita | bloquear build |
| G11 | PASSOU_OFFLINE | ext4 FSCK, SHA por arquivo, allowlist e negativo deliberado em cópia | bloquear OTA |
| G12 | PASSOU_OFFLINE | OTA ZIP verify/write/restore assinados, caminhos imutáveis, hashes relidos | bloquear staging |
| G13 | PASSOU_OFFLINE | pendrive com hashes após eject/replug e backups originais em mídia independente | bloquear qualquer flash |
| G14 | BLOQUEADO_CAMPO até nova evidência | recuperação sem Android comprovada, OTA restore realmente ensaiado | NOVO FLASH PROIBIDO |
| G15 | PASSOU_OFFLINE | manifesto, progresso, NEXT_TASK, status em Git, artefatos grandes fora do Git | release documental |

### Como usar `gates.json`

Copiar `modelos/gates_template.json` para `ENTREGA_ROM_05/gates.json`, preservar `evidence` e `status` para cada gate. O script `scripts/check_gates.py` é estritamente read-only. **Nunca** editar à mão `PASSOU` para disfarçar teste ausente. A aprovação offline **não** autoriza flash: G14 precisa de prova independente.

### Comandos dirigidos (validar caminhos no HEAD)

```powershell
# PowerShell; não faz ADB na central
cd C:\308OS
git status --short
git rev-parse HEAD
python -m unittest discover -s tests -v
pwsh -NoProfile -File tests/test_scripts.ps1
cd android
.\gradlew.bat --no-daemon testEvalDebugUnitTest testLauncherDebugUnitTest
```

**Gate final**: workflow `.github/workflows/ci.yml` executado no commit final, sem falha ou jobs cancelados. Medir PSS/CPU no AVD API25 antes/depois e testar inicialização HOME, ré sintética, telefone/AA sintéticos. **Não** abrir ADB no veículo sem sessão de campo autorizada.

### Métricas de OBD sugeridas para campo, não inventar agora

- 3 conexões independentes com novo adaptador, sem `OTHER_INSTANCE`.
- Janela de 30 minutos/500+ requests quando viável, p50/p90/p99 por comando, taxa DATA somente de comandos efetivamente tentados, lacuna máxima de RPM e tentativas de reinit.
- Controle de chamada e ACC: nenhuma gravação de viagem duplicada, sem socket competindo.
- Bitmap `0100/0120/0140` do veículo, classificado como observado; suporte opcional NÃO presumido.
- Fotos e logs de diagnóstico sanitizados; nomes/MAC/VIN fora de logs de CI/Git.
