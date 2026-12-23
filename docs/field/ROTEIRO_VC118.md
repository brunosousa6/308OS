# Roteiro da vc118 TESTE (visita de 23/12/2026, 17:40)

O kit (peças ESP32) não está no carro. Nesta visita valem K01 a K05; do kit, só a tela vazia e o interruptor.

## Preparar (Claude, carro parado, depois do "ok" do Bruno)
1. Conectar e conferir: vc117 instalada, um só processo `br.os308.shell`.
2. Backup dos dados em `backups/app_20261223_pre_vc118/`, conferindo tamanho e SHA-256.
3. `adb install -r` da vc118 TESTE; conferir um processo só e nenhum `FATAL` no logcat.
4. Abrir o logcat em `diagnostics/drive_20261223_1740/`.

Volta: `adb install -r -d backups/apk/117_launcher_TESTE_aa4098a31969.apk`. O `-d` só funciona em APK depurável.

## Parado
- [ ] Início: "Portas e mala: ok" com tudo fechado; abrir uma porta e ver se o texto cabe (K01).
- [ ] Ajustes › Viagens: o botão que estava sem texto e os três da linha dele (K01).
- [ ] Ajustes: "Medir desempenho e saúde do motor" e "Kit do carro" ligados; o teclado não abre sozinho.
- [ ] Carro › Mais › Diagnóstico: abrir "Saúde do motor", "Desempenho" e "Kit do carro". O kit deve dizer que não há módulo.
- [ ] Desligar e ligar o "Kit do carro": o app segue normal.
- [ ] Motor ligado: o OBD não acusa falha por dado que o carro não tem (K02).

- [ ] Início: abrir outra tela e voltar; a folha balança em cerca de 1 s. Se não, ler `settings get global animator_duration_scale` (0 desliga toda animação).

## Andando, em uso normal
- Folha ECO: depois de 2 km ganha cor (verde, amarelo ou vermelho) e não volta a cinza por uma falha curta do OBD.
- Não olhar nem tocar na tela: os dados ficam gravados.
- "Desempenho" mostra só "disponível com o carro parado".
- O logcat registra borboleta, rotação e velocidade. A pergunta é se a borboleta deste carro passa de 70%: sem isso, nenhuma arrancada é guardada.
- Não fazer arrancada nem frenagem forte para o teste.

## Parado de novo
- [ ] Desempenho: quantas marchas aprendeu ("aprendendo: N de 5") e se a marcha estimada faz sentido.
- [ ] Desligar a ignição, esperar 10 s e religar: "Saúde do motor" mostra uma viagem a mais, uma só ("juntando dados: 1 viagem").

## Resultado
Preencher aqui, com hora. `FEITO_CAMPO` só com a resposta do Bruno.
