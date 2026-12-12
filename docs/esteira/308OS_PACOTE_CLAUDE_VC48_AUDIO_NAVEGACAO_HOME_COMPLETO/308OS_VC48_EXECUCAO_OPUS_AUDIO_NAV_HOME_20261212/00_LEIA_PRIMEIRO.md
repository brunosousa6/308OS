# 308OS — ESTEIRA DE EXECUÇÃO VC48 · ÁUDIO NATIVO PERSISTENTE + NAVEGAÇÃO MINI WAZE + SETA NA HOME

**Este ZIP é uma ordem de EXECUÇÃO para Claude Code Opus, não um pedido de planejamento.**

- Data da auditoria: **2026-12-12**.
- GitHub: `brunosousa6/308OS`.
- **HEAD efetivamente consultado:** `0d70d5f38dad9d194a584a816e8d3113cc31c373` (main, vc47 0.14.5-alpha, CI `48878420671` verde).
- `SESSION_HANDOFF.md` registra **vc47 instalada** na central sobre ROM 0.8, mas não há auditoria física nova feita por este pacote.
- Próximo candidato proposto: **APK vc48** (validar regras de versão do repo; não gerar ROM no mesmo trabalho).
- Branch sugerida: `feat/vc48-native-audio-boot-mini-navigation`.
- Executor principal: **Claude Code Opus**, como gerente de implementação e revisor. Agentes: Sonnet/Haiku, máximo 2 agentes simultâneos, **sem Codex**.

## O que deve ser entregue

1. **Som nativo NWD persistente**: perfil que o usuário CAPTUROU e CONFIRMOU no hardware, reaplicado de forma opt-in na inicialização somente após NWD pronta, com verificações de leitura antes/depois, limite de tentativas e opção de desligar/voltar.
2. **Home V3 com navegação real em miniatura**: seta de manobra acima do carro central + distância, rua e estado de rota vindos de mensagens efetivas de navegação do motor Android Auto. Sem desenho de manobra quando não há evento confiável.
3. **Fluxo Waze minimizado**: melhorar abrir/voltar à Home e manter instruções **sonoras** da navegação enquanto a sessão AA estiver minimizada; sem alegar API pública inexistente para radares. Implementar alerta visual de radar **somente se** um evento explícito e verificado for obtido por fonte permitida. Nunca fabricar alertas.
4. **Regressão integral**: áudio FM/BT/AA, chamadas, ré, nav, carro, OBD, viagens, capa do álbum, AA dividido vc47, tela 1024x600, process ownership O-08.
5. **AVD visível e clicável** via `scripts/avd_clickable.ps1`; demo eval com cenários **SIMULADO**; testes automatizados; APK candidato e rollback. Não terminar só com book.

## O que NÃO refazer

O GitHub já implementa: Cockpit V3 com carro central (`CockpitV3Layout`); mini-player AA com capa real, progresso e animação (`AaHomeCard` + AIDL v6); AA dividido 75/25 e coluna `Minha viagem` padrão; ECO vetorial e `TripNowPresenter`. **Reaproveitar tudo.**

### Riscos aceitos e fronteiras
- ROM 0.8 continua no carro; **não instalar ROM nova**, não dar flash em `system`/`boot`, não mexer em driver/HAL no dispositivo nesta esteira.
- Não alterar comandos CAN nem enviar consultas/quadros ao veículo.
- Não escrever em `Settings.System` como substituto de comando NWD; **tx6 via NwdMediaGuard + NwdMediaBinderLink**.
- Não mexer em volume, mudo, ganho do amplificador, roteamento de chamadas, áudio de ré ou DSP global para tentar consertar EQ.
- Nunca ativar restauração automática sem opção explícita habilitada pelo usuário e **perfil manualmente testado**. A implementação pode estar pronta com toggle OFF.
- Emulação não valida áudio físico, funcionamento do Waze no telefone ou alerta real de radar; registrar `PENDENTE_CAMPO`.
- A central sofreu problema de **2 processos simultâneos após install-r** (O-08). Não causar reaplicações duplicadas.

## Ordem de leitura (OBRIGATÓRIA)

1. `01_ESTADO_GIT_PROVAS_E_LACUNAS.md`
2. `02_DECISOES_PRODUTO_E_NAO_NEGOCIAVEIS.md`
3. `03_MAPA_CODIGO_E_ARQUIVOS.md`
4. `04_AUDIO_CAUSA_RAIZ_E_CAPTURA.md`
5. `05_AUDIO_RESTORE_BOOT_RECEITA.md`
6. `06_AUDIO_CAMPO_TESTES_E_ROM.md`
7. `07_NAVEGACAO_PROTOCOLO_AA.md`
8. `08_SETA_HOME_MODELOS_ANIMACAO.md`
9. `09_WAZE_MINIMIZADO_RADAR_LIMITES.md`
10. `10_TESTES_AVD_CI_RELEASE.md`
11. `11_AGENTES_BRANCHES_ESFORCOS.md`
12. `12_GATES_DEPENDENCIAS_CRITERIOS.md`
13. `13_INSTRUCAO_OPERACIONAL_CLAUDE.md`
14. `REFERENCIAS/*`, `AGENTES/*`, `CODIGO_REFERENCIA/*`, `MODELOS/*`, `RELATORIOS/*`

## Primeira ação do Claude (no root do repositório)

```bash
git status --short
git remote -v
git fetch origin main
git log -1 --format='%H %ci %s' origin/main
# Se a main avançou, manter os objetivos, atualizar anchors e registrar divergências.
git switch -c feat/vc48-native-audio-boot-mini-navigation origin/main
```

Não presumir que os comandos rodaram se o ambiente não permitir. Registrar saída e falhas. **Não executar instalação no carro sem autorização específica naquele momento**.

## Arquivos de suporte

- `MODELOS/matriz_tarefas.json`: backlog executável com donos, caminhos, dependências, evidências.
- `MODELOS/gates.json`: contrato de aceite.
- `MODELOS/cenarios_navegacao.json`, `MODELOS/cenarios_audio.json`: fixtures simuladas (não produção).
- `CODIGO_REFERENCIA/*`: políticas Java puras de exemplo, compiláveis isoladamente com `javac` — **NÃO são patch direto**; o agente deverá ligá-las às classes reais e testes Android.
- `SCRIPTS/coleta_audio_readonly.ps1`: somente `adb getprop` e `settings get`, nunca envia comandos.
- `RELATORIOS/RELATORIO_FINAL_MODELO.md`: entregar preenchido e com links para logs/capturas reais quando existirem.

**Resultado mínimo aceitável:** APK vc48 com navegação real na Home e arquitetura de áudio nativo auto-restore pronta, simulada e testada. A ativação automática no carro só passa de experimental para habilitável após ensaio manual de som e reinício, documentado no Gate A7.
