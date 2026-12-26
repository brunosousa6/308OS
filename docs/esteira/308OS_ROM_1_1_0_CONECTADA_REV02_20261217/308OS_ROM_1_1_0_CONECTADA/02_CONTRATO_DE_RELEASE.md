# Contrato da 1.1.0

## Para cada onda virar APK no carro

- Suítes Python e Android verdes; nenhum teste novo pulado.
- Função nova desligada de fábrica, com chave visível em Ajustes.
- Com tudo desligado, o comportamento é igual ao da 1.0 (F15).
- Captura 1024x600 de cada tela nova.

## Para gravar a ROM 1.1.0

| Gate | Exigência | Estado hoje |
|---|---|---|
| G1 Volta garantida | F01: original restaurado e recovery acessível sem Android | Dispensado pelo Bruno em 25/12/2026; **não provado** |
| G2 Bluetooth | F03: 20 de 20 partidas sem reiniciar | Não feito |
| G3 Testes de ROM no CI | C03 verde | Não feito |
| G4 Volume | C04 e F02 | Não feito |
| G5 Ondas | Campo aprovado das funções que vão ligadas | Não feito |
| G6 Imagem | Diferença para a 1.0 só em APK, nome da ROM, recursos, CanAllInOne (ADR-028) e 2 bytes do `gocsdk_xr829` (ADR-031) | Feito offline em 25/12/2026 (`APROVAVEL=SIM`) |
| G7 Desempenho | PSS até 8 MB acima da 1.0; Android Auto sem piora em F10 | Não feito |

## Segurança ao dirigir

- Em movimento ou sem velocidade confiável: nome e quantidade, nunca o texto.
- Ré esconde tudo. Chamada tem prioridade sobre mensagem.
- Nada de teclado. Frase pronta em movimento só se o Bruno ligar a opção.
- Radar é apoio: a placa vale mais que a base.

## Privacidade

- Mensagens só na memória, por no máximo 2 horas. Apagadas ao desligar a função ou esquecer o celular.
- Nome, número e texto fora de log, caixa-preta, exportação e backup.
- A ponte fala só com o celular pareado, na rede do próprio celular. Sem nuvem.

## Pronto significa

Código no Git, teste automático, campo aprovado e reversão testada. Faltando um deles, escreva qual.
