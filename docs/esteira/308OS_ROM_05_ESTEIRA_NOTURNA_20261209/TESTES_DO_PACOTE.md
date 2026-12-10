# Verificação do pacote de instruções

Apenas as ferramentas de conferência **deste pacote** foram executadas no ambiente de criação. O repositório real, a imagem original de 2 GiB, os APKs proprietários e o `system.img` novo não estão neste container e NÃO foram compilados/testados aqui.

Comando executado:

```bash
python -m unittest discover -s tests -v
```

Resultado: **6/6 testes PASSOU**, 0 falhas. Cenários: gates pendentes bloqueiam release, pedido de autorização de flash sempre recusado, aprovação AVD não serve para gate da imagem ext4, geração de hashes e recusa de sobrescrita, recusa de `.part`/destino aninhado, inventário não confunde hash não executado com hash válido.

**Estado real dos gates no template:** G00..G17 = `PENDENTE`. A ROM 0.5 e os seus pacotes OTA **ainda precisam ser criados pelo Claude no computador que contém o projeto e as imagens**.
