# ROTEIRO_VISITA_2B — continuação da visita 2, vc108 TESTE (plano curto)

Escrito em 21/12/2026. **Atualização 18:3x:** a visita começou às 18:08 (`diagnostics/drive_20261221_1808/`). Já feitos: backup, 6d (regras lidas) e 3B na vc108, que **recusou** com "ACC desconhecido ou dado vencido" (motor ligado). Às 18:2x a **vc109 TESTE foi instalada** (ver `docs/field/ENTREGA_VC109.md`). O que falta está na seção "Com a vc109" abaixo.
O app na central já é o **vc108 TESTE** (`1.1.0-onda2-teste`, `backups/apk/108_launcher_TESTE_fae59c6249e1.apk`, SHA-256 `fae59c6249e1233d658279bb49f54fb4865d5ca750aea0e5c8b853f40fb3f598`). Na visita a vc109 TESTE foi instalada por cima (ver o topo).
Detalhes de cada passo: `docs/field/ROTEIRO_VISITA_2.md` (os números abaixo apontam para lá). Regras da visita: as mesmas de lá (seção "Regras da visita"), trocando vc107 por vc108.
Classes: **[C]** confirmado · **[P]** provável · **[N]** não verificado.

## Com a vc109 (próxima parada)

1. **Foto do CAN TYPE SET** (passo 1 abaixo), se ainda não foi feita.
2. **3B de novo:** Carro › Caixa CAN, "Atualizar Trip e autonomia" (2 toques), com o motor ligado e o carro parado. Esperado: envia os 3 quadros ou recusa por outro motivo. Anotar o texto e fotografar o painel.
3. **Botões novos de Ajustes › Viagens**, na ordem da `ENTREGA_VC109.md`: corrigir o custo (2 toques), usar o preço do último abastecimento e marcar 13/12 como parcial. Fotografar antes e depois.
4. **F18 parado:** 20 trocas de aba. O PC mede (bloco `vc109_20trocas_parado`). Andando já foi medido (p99 53–65 ms).
5. **Aba Carro:** andando já medido (~8 quadros/s, p99 21 ms).
6. Depois: F21 (2), F17 (4), AA (5), haste (6b), como abaixo.

## Antes de começar (5 min · parado)

1. Runbook, passos 0 e 1: `pwsh scripts/01_connect.ps1 -Ip <ip>`. Na última visita o IP era `10.90.252.34` (o hotspot mudou de faixa).
2. Pasta nova `<D>` = `diagnostics/drive_<AAAAMMDD_HHMM>/` e logger: `pwsh scripts/15_field_logger.ps1 -Serial <ip:5555> -SessionDir <D> -MaxMB 50`.
3. Conferir `versionName 1.1.0-onda2-teste`, `versionCode 109`, 1 processo `br.os308.shell`. Backup `<D>/app_inicio.tar`.

## Ordem

| # | O que | Onde está o detalhe | Condição | Min |
|---|---|---|---|---|
| 1 | Foto do CAN TYPE SET (código 16176699) | passo 4 | parado | 5 |
| 2 | F21 Caixa CAN: ao vivo, consultar, relógio | passo 2, F21 | parado, motor ligado | 12 |
| 3 | 3B botão "Atualizar Trip e autonomia" (só 1 consulta) | passo 3B | parado, ACC ligado | 5 |
| 4 | F17 apagar histórico, com desfazer | passo 2, F17 | parado | 6 |
| 5 | Android Auto com ligação de teste | passo 5 (5b, 5c, 5d) | parado, passageiro opera | 17 |
| 6 | Haste e Spotify | passo 6b e 6d | parado | 7 |
| 7 | F19 tanque, "Enchi" — **só se abastecer** | passo 2, F19 | posto, motor desligado | 10 |
| | **Total** dos passos 1 a 6 (sem o F19) | | | **52** |
| | Com o início (5) e o fim (5) | | | **62** |

**Fora desta visita:** C40 (zerar a Trip A, passo 3) fica para depois do F04 e do F19. Zerar a Trip A não tem desfazer. Por isso o 3B aqui é só a consulta 1 (não há "antes e depois").

## 1 — Foto do CAN TYPE SET (passo 4)

- Abrir a configuração da caixa CAN da NWD até "CAN TYPE SET". **Só olhar e fotografar.** Não tocar em item de lista, OK, Salvar ou Aplicar. Sair com Voltar.
- Coletar: `<D>/c44/can_type_set.jpg` e foto final do modelo ({1-81-98}).
- Aborto: pediu senha ou algo mudou → parar e anotar.

## 2 — F21 Caixa CAN (passo 2, F21)

- A chave da Caixa CAN já vem ligada no TESTE. Ao vivo, consultar e relógio, como no roteiro original. **Não iniciar o "Aprender" e não tocar em "Ajustar data e hora do Android".**
- Coletar: `<D>/f21/` (fotos com os nomes do roteiro original).

## 3 — Botão da Trip, C41 (passo 3B, só a consulta 1)

- Na visita de 21/12 o `canapp_debug` já estava em 1 [C]. Se o botão recusar, o texto da tela é o resultado: **não mexer em `Settings.System`**.
- Dois toques em até 5 s, esperar ~1,5 s. Uma tentativa. Anotar o texto da tela e conferir com a foto do painel.
- Coletar: `<D>/c41/` (`c41_antes.png`, foto do painel, `c41_logcat.txt`, `c41_resultado.csv`).
- Aborto: qualquer quadro fora de `FD 04 8F 33/34/35` no log → "Parar consultas" e anotar.

## 4 — F17 apagar histórico (passo 2, F17)

- Marcadas → desfazer; um mês → desfazer; tudo → desfazer. A viagem atual não pode sumir.
- Só começar com o `<D>/app_inicio.tar` feito e conferido (md5 central = PC). Conferir a contagem nas fotos.
- Coletar: `<D>/f17/`.

## 5 — Android Auto com ligação de teste (passo 5)

- O vc108 TESTE traz o PhoneStatus ligado. Sem trocar de APK. `<D>/app_pre_aa.tar` antes.
- 5b conectar (celular no cabo, música tocando) · 5c chamadas 1 a 7 (contato de teste; **não anotar nome nem número**) · 5d 20 trocas com o AA ativo, bloco `aa_20trocas` no `<D>/f18/gfx.txt`.
- Coletar: `<D>/aa/` e a verificação de privacidade no PC (0 ocorrências do nome e dos últimos dígitos).

## 6 — Haste e Spotify (passo 6b e 6d)

- 6b: Spotify tocando, Shell no topo. 3 toques na haste com 30 s entre eles, falando a hora. Ver a linha "Tecla 0x20" na Caixa CAN e se a tela CAN da NWD abriu. Anotar se o Spotify morreu.
- 6d: só leitura das regras (`settings get system whitelist_packagename`, `background_services_limit_count`, `kill_background_services`; `ls -l /nwdappconfig/app/BackgroundManager.ini`). **Não alterar nada.**
- Coletar: `<D>/nwd_can/`.

## 7 — F19 tanque (passo 2, F19) — só se abastecer

- Encher o tanque. Fotos do painel antes e depois, da bomba e do app. Esperar a autonomia subir 50 km parado; apertar "Enchi".
- Com a vc108 o formulário ainda não mostra o combustível: anotar à mão se foi gasolina ou etanol.
- Coletar: `<D>/f19/`.

## Fim (5 min)

1. Parar o logger. `<D>/app_fim.tar`. `ps`: 1 processo.
2. Devolver como estava: AA desconectado, volume e fonte de áudio, aba Início. O app fica na vc109 TESTE (NORMAL por `adb install -r`, se o dono quiser).
3. Registrar no `STATUS.md`. Resultado de campo só o dono marca.

## Cabo PSA DIAG (C37) — só quando o cabo estiver pronto (a partir de 22/12)

Fora desta visita. Mesmo texto no card C37 (`docs/esteira/308OS_ROM_1_1_0_CONECTADA_REV02_20261217/308OS_ROM_1_1_0_CONECTADA/CARDS/C37.md`).

1. **Modificar o cabo (no conector macho, o que vai no carro):** fio do pino 6 para o pino 3; fio do pino 14 para o pino 8. Só se os terminais 3 e 8 existirem no macho. A fita parece ter só 9 vias: conferir antes de soltar qualquer fio.
2. **Multímetro (cabo fora do carro e do ELM):** carro 3 → ELM 6; carro 8 → ELM 14; carro 4, 5, 7 e 16 direto no mesmo pino do ELM; carro 6 e 14 isolados; carro 16 sem continuidade com 4 e com 5. Qualquer falha: não ligar no carro.
3. **Leitura:** carro parado, ignição ligada, **motor desligado**. `py tools/c37_bsi_leitura.py --port COMx` (só leitura; precisa de `pyserial`; log em `diagnostics/c37/`, fora do Git).
4. Trazer o log para o PC. O enlace real no app só é feito depois desse log.
