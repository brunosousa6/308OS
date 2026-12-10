# 09 — O que deve existir na pasta de entrega e como continuar

## Estrutura obrigatória no PC do Claude

```text
C:\308OS\ENTREGA_ROM_05\
  RESUMO_EXECUTIVO.md                 # primeira página da manhã
  PROGRESSO.md                        # registro incremental com timestamps
  NEXT_TASK.md                        # retomada precisa se interromper
  gates.json                          # status dos G00..G17 e evidência
  baseline.json                       # HEAD/branch/sha da base
  manifest_release.json               # hashes de artefatos reais
  SHA256SUMS.txt                       # checksums verificáveis
  RESULTADOS_TESTES.md                # comandos, rc, logs, total e skips
  DIFERENCAS_ROM.md                   # diff contra original/0.4 + origem
  RISCOS_RESTANTES.md                 # risco de recovery e funcionalidades
  REFERENCIAS_EXTERNAS.md             # projetos consultados + licença
  PLANO_VISITA.md                     # roteiro aprovado para próxima visita
  USB_STAGING\
    ROM_05\                         # somente quando G15 passar
      CANDIDATE\system_308os-7.1-0.5-integrado.img
      ORIGINAL\system_original.img
      1_TESTE_nao_grava_0.5.zip
      2_INSTALAR_rom_0.5.zip
      3_RESTAURAR_original.zip
      MANIFEST_RELEASE.json
      SHA256SUMS.txt
      LEIA_ANTES.txt
```

A imagem pode permanecer em `firmware/builds/...` e ser referenciada por manifesto se copiá-la criaria uso de disco excessivo; **não inventar arquivo** que ainda não foi criado. O diretório USB_STAGING não substitui o backup de recuperação do projeto. Binários e chaves ficam fora do Git.

## Template mínimo do RESUMO_EXECUTIVO.md

```markdown
# ROM 308 OS 0.5 — estado do laboratório

- HEAD inicial / HEAD final: ...
- Sistema base: NWD K2001N Android 7.1.1 / hash original: ...
- Candidata: NOVA_ROM / ROM_NAO_GERADA
- `system.img`: caminho real / tamanho / SHA256 REAL ou AUSENTE
- APK integrante: versionCode / signer / API / ABI ou AUSENTE
- OTA teste: path / SHA / verificação; OTA instalação: ...; restauração: ...
- Gates: XX PASSOU_OFFLINE / YY PASSOU_AVD / ZZ BLOQUEADO_CAMPO / N FALHOU
- Funcionalidades incorporadas: com prova dos testes
- Funcionalidades somente observação / feature flag OFF:
- Regressões identificadas:
- Backup independente: verificado / não verificado
- Recuperação sem Android: NÃO_COMPROVADA até ensaio real
- Próxima ação local segura:
- Ação de campo requer autorização: SIM
```

## Se a noite não bastar

1. Não gerar ZIP `2_INSTALAR...` se a imagem não passou G14.
2. Preservar todas as tarefas já aprovadas, com commits pequenos de código, documentação e testes, sem binários proprietários.
3. Em `NEXT_TASK.md`, escrever **próximo comando, pré-condições, motivos, arquivos editáveis, teste que falhou e o que NÃO deve ser refeito**.
4. Continuar em próxima tarefa independente segura. Após duas falhas iguais, coletar evidência do bloqueio, escolher correção fundamentada ou escalar modelo; não tentar indefinidamente a mesma ação.
5. Não migrar para entrega de APK na central para “cumprir prazo”. Manter a ROM 0.4 como versão em operação até a 0.5 estar realmente preparada.
6. Se a sessão do Claude Code terminar por timeout/créditos/desconexão, um relatório de retomada confiável é obrigatório. **Não alegar execução assíncrona ou que o trabalho continuará sem processo ativo.**

## Política de commits

- Código/testes/docs no Git; imagens OEM, ROM gerada, ZIPs, chaves, logs de dispositivos, MAC/telefone/serial no `.gitignore` ou fora do repo.
- Se fizer commit na `main`, revisar testes e respeitar alterações feitas por outros; preferir branch de trabalho isolada se existir trabalho concorrente no mesmo PC. Nunca usar `git reset --hard`, `git clean -fdx` ou sobrescrever backup para resolver conflito.
- `SESSION_HANDOFF.md` e `STATUS.md` devem exibir o fato recente de 09/12: ROM 0.4 instalada e 0.5 ainda candidata.

## Critério de qualidade

O pacote deve permitir que o proprietário identifique sem esforço: **(a)** o que mudou no Android, **(b)** o que é hardware real versus simulação, **(c)** se o pacote OTA está íntegro, **(d)** como instalar sob supervisão, **(e)** como abortar, **(f)** o que ainda não foi provado. Segurança e integridade prevalecem sobre velocidade de entrega.
