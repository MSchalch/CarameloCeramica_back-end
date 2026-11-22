-- =================================================================================
-- Migration V14: Massa rica de dados para cenários de teste, Dashboard de Vendas,
-- Fluxo de Pedidos/Trocas e Histórico Distinto de Clientes para o Chatbot IA
-- Totalmente idempotente e resiliente a IDs (busca peças por SKU e clientes por email)
-- =================================================================================

-- 1. Inserção de 3 novos clientes com perfis distintos para testes do Chatbot IA e E-commerce
INSERT INTO clientes (data_cadastro, codigo_cliente, nome, genero, data_nascimento, cpf, telefone, email, senha, ranking, ativo, preferencias_estilo)
VALUES
(NOW(), 'CLI-GABRIELA-04', 'Gabriela Duarte', 'Feminino', '1994-04-12', '390.533.447-05', '(41) 99123-4567', 'gabriela.duarte@email.com', '123456', 4, TRUE,
 'Estilo Café & Chá Artesanal • Xícaras e Canecas de Argila Tabaco e Terracota • Uso diário no café da manhã e chá da tarde'),
(NOW(), 'CLI-HELENA-05', 'Helena Martins Pereira', 'Feminino', '1990-09-27', '842.619.205-11', '(48) 99876-5432', 'helena.pereira@email.com', '123456', 5, TRUE,
 'Arquitetura & Decoração Botânica • Vasos Esculturais e Cachepôs Orgânicos • Argila Shino Craquelada e Arenito Natural'),
(NOW(), 'CLI-RAFAEL-06', 'Rafael Almeida Souza', 'Masculino', '1986-07-03', '617.348.920-48', '(51) 99234-8765', 'rafael.souza@email.com', '123456', 5, TRUE,
 'Chef Anfitrião & Forno • Travessas Retangulares, Ovais e Pratos de Jantar resistentes ao forno • Argila Grés e Tabaco')
ON CONFLICT (email) DO NOTHING;

-- 2. Usuários correspondentes para login (senha padrão de testes: 123456)
INSERT INTO usuarios (data_cadastro, nome, login, senha, perfil, ativo, cliente_id)
SELECT c.data_cadastro, c.nome, c.email, c.senha, 'CLIENTE', c.ativo, c.id
FROM clientes c
WHERE c.email IN ('gabriela.duarte@email.com', 'helena.pereira@email.com', 'rafael.souza@email.com')
ON CONFLICT (login) DO NOTHING;

-- 3. Endereços e Cartões de Crédito para os novos clientes (evitando duplicidade)
DO $$
DECLARE
    v_gabriela_id BIGINT;
    v_helena_id BIGINT;
    v_rafael_id BIGINT;
    v_beatriz_id BIGINT;

    v_gabriela_end BIGINT;
    v_helena_end BIGINT;
    v_rafael_end BIGINT;
    v_beatriz_end BIGINT;

    v_gabriela_card BIGINT;
    v_helena_card BIGINT;
    v_rafael_card BIGINT;
    v_beatriz_card BIGINT;

    -- IDs dinâmicos das peças por SKU
    p_bwl1 BIGINT; -- Bowl Terracota Rústico (65.00)
    p_bwl2 BIGINT; -- Tigela Orgânica Verde Folha (89.00)
    p_bwl3 BIGINT; -- Bowl Texturizado Areia (58.00)
    p_bwl4 BIGINT; -- Bowl Profundo Argila Shino (115.00)
    p_prt5 BIGINT; -- Prato Raso Argila Arenito (78.00)
    p_prt6 BIGINT; -- Prato de Sobremesa Terracota (54.00)
    p_prt7 BIGINT; -- Prato Fundo Esmalte Turquesa (92.00)
    p_prt8 BIGINT; -- Prato de Pão Orgânico Marfim (44.00)
    p_xic9 BIGINT; -- Caneca Artesanal Cacau (48.00)
    p_xic10 BIGINT; -- Xícara de Café Espresso Rústica (35.00)
    p_xic11 BIGINT; -- Caneca Rústica Café & Mel (62.00)
    p_xic12 BIGINT; -- Xícara de Chá Japonesa Shino (75.00)
    p_vas13 BIGINT; -- Vaso Solitário Areia & Cal (120.00)
    p_vas14 BIGINT; -- Vaso Orgânico Terracota Crua (98.00)
    p_vas15 BIGINT; -- Cachepô Redondo Salmão Suave (85.00)
    p_vas16 BIGINT; -- Vaso Ânfora Escultural (195.00)
    p_trv17 BIGINT; -- Travessa Retangular Fornada (135.00)
    p_trv18 BIGINT; -- Travessa Oval Cerâmica Tabaco (110.00)
    p_trv19 BIGINT; -- Prato de Servir Redondo Rústico (99.00)
    p_trv20 BIGINT; -- Petisqueira Tripla Artesanal (82.00)

    v_ped BIGINT;
BEGIN
    SELECT id INTO v_gabriela_id FROM clientes WHERE email = 'gabriela.duarte@email.com' LIMIT 1;
    SELECT id INTO v_helena_id   FROM clientes WHERE email = 'helena.pereira@email.com' LIMIT 1;
    SELECT id INTO v_rafael_id   FROM clientes WHERE email = 'rafael.souza@email.com' LIMIT 1;
    SELECT id INTO v_beatriz_id  FROM clientes WHERE email = 'beatriz.rocha@email.com' LIMIT 1;

    -- Endereços
    IF v_gabriela_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM enderecos WHERE cliente_id = v_gabriela_id) THEN
        INSERT INTO enderecos (data_cadastro, identificacao, tipo_residencia, logradouro, numero, bairro, cep, cidade, estado, pais, observacoes, tipo_endereco, cliente_id)
        VALUES (NOW(), 'Apartamento Batel', 'Apartamento', 'Rua Coronel Dulcídio', '840', 'Batel', '80420-170', 'Curitiba', 'PR', 'Brasil', 'Bloco B Apto 91', 'AMBOS', v_gabriela_id);
    END IF;

    IF v_helena_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM enderecos WHERE cliente_id = v_helena_id) THEN
        INSERT INTO enderecos (data_cadastro, identificacao, tipo_residencia, logradouro, numero, bairro, cep, cidade, estado, pais, observacoes, tipo_endereco, cliente_id)
        VALUES (NOW(), 'Estúdio Lagoa', 'Casa', 'Servidão das Flores', '215', 'Lagoa da Conceição', '88062-200', 'Florianópolis', 'SC', 'Brasil', 'Casa com jardim', 'AMBOS', v_helena_id);
    END IF;

    IF v_rafael_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM enderecos WHERE cliente_id = v_rafael_id) THEN
        INSERT INTO enderecos (data_cadastro, identificacao, tipo_residencia, logradouro, numero, bairro, cep, cidade, estado, pais, observacoes, tipo_endereco, cliente_id)
        VALUES (NOW(), 'Residência Moinhos', 'Apartamento', 'Rua Padre Chagas', '410', 'Moinhos de Vento', '90570-080', 'Porto Alegre', 'RS', 'Brasil', 'Portaria 24h', 'AMBOS', v_rafael_id);
    END IF;

    -- Cartões de Crédito
    IF v_gabriela_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM cartoes_credito WHERE cliente_id = v_gabriela_id) THEN
        INSERT INTO cartoes_credito (data_cadastro, numero, nome_impresso, bandeira, codigo_seguranca, preferencial, cliente_id)
        VALUES (NOW(), '5412751234123456', 'GABRIELA DUARTE', 'MASTERCARD', '412', TRUE, v_gabriela_id);
    END IF;

    IF v_helena_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM cartoes_credito WHERE cliente_id = v_helena_id) THEN
        INSERT INTO cartoes_credito (data_cadastro, numero, nome_impresso, bandeira, codigo_seguranca, preferencial, cliente_id)
        VALUES (NOW(), '4539148803436467', 'HELENA M PEREIRA', 'VISA', '884', TRUE, v_helena_id);
    END IF;

    IF v_rafael_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM cartoes_credito WHERE cliente_id = v_rafael_id) THEN
        INSERT INTO cartoes_credito (data_cadastro, numero, nome_impresso, bandeira, codigo_seguranca, preferencial, cliente_id)
        VALUES
        (NOW(), '6362970000001234', 'RAFAEL A SOUZA', 'ELO', '519', TRUE, v_rafael_id),
        (NOW(), '5200828282828210', 'RAFAEL ALMEIDA SOUZA', 'MASTERCARD', '703', FALSE, v_rafael_id);
    END IF;

    -- Recupera endereços e cartões
    SELECT id INTO v_gabriela_end  FROM enderecos WHERE cliente_id = v_gabriela_id LIMIT 1;
    SELECT id INTO v_helena_end    FROM enderecos WHERE cliente_id = v_helena_id LIMIT 1;
    SELECT id INTO v_rafael_end    FROM enderecos WHERE cliente_id = v_rafael_id LIMIT 1;
    SELECT id INTO v_beatriz_end   FROM enderecos WHERE cliente_id = v_beatriz_id LIMIT 1;

    SELECT id INTO v_gabriela_card FROM cartoes_credito WHERE cliente_id = v_gabriela_id LIMIT 1;
    SELECT id INTO v_helena_card   FROM cartoes_credito WHERE cliente_id = v_helena_id LIMIT 1;
    SELECT id INTO v_rafael_card   FROM cartoes_credito WHERE cliente_id = v_rafael_id LIMIT 1;
    SELECT id INTO v_beatriz_card  FROM cartoes_credito WHERE cliente_id = v_beatriz_id LIMIT 1;

    -- Busca dinâmica das peças pelo SKU
    SELECT id INTO p_bwl1  FROM pecas WHERE sku = 'CER-BWL-001' LIMIT 1;
    SELECT id INTO p_bwl2  FROM pecas WHERE sku = 'CER-BWL-002' LIMIT 1;
    SELECT id INTO p_bwl3  FROM pecas WHERE sku = 'CER-BWL-003' LIMIT 1;
    SELECT id INTO p_bwl4  FROM pecas WHERE sku = 'CER-BWL-004' LIMIT 1;
    SELECT id INTO p_prt5  FROM pecas WHERE sku = 'CER-PRT-005' LIMIT 1;
    SELECT id INTO p_prt6  FROM pecas WHERE sku = 'CER-PRT-006' LIMIT 1;
    SELECT id INTO p_prt7  FROM pecas WHERE sku = 'CER-PRT-007' LIMIT 1;
    SELECT id INTO p_prt8  FROM pecas WHERE sku = 'CER-PRT-008' LIMIT 1;
    SELECT id INTO p_xic9  FROM pecas WHERE sku = 'CER-XIC-009' LIMIT 1;
    SELECT id INTO p_xic10 FROM pecas WHERE sku = 'CER-XIC-010' LIMIT 1;
    SELECT id INTO p_xic11 FROM pecas WHERE sku = 'CER-XIC-011' LIMIT 1;
    SELECT id INTO p_xic12 FROM pecas WHERE sku = 'CER-XIC-012' LIMIT 1;
    SELECT id INTO p_vas13 FROM pecas WHERE sku = 'CER-VAS-013' LIMIT 1;
    SELECT id INTO p_vas14 FROM pecas WHERE sku = 'CER-VAS-014' LIMIT 1;
    SELECT id INTO p_vas15 FROM pecas WHERE sku = 'CER-VAS-015' LIMIT 1;
    SELECT id INTO p_vas16 FROM pecas WHERE sku = 'CER-VAS-016' LIMIT 1;
    SELECT id INTO p_trv17 FROM pecas WHERE sku = 'CER-TRV-017' LIMIT 1;
    SELECT id INTO p_trv18 FROM pecas WHERE sku = 'CER-TRV-018' LIMIT 1;
    SELECT id INTO p_trv19 FROM pecas WHERE sku = 'CER-TRV-019' LIMIT 1;
    SELECT id INTO p_trv20 FROM pecas WHERE sku = 'CER-TRV-020' LIMIT 1;

    -- =========================================================================
    -- 4. HISTÓRICO DE COMPRAS DA GABRIELA (Foco: Xícaras & Café da Manhã)
    -- =========================================================================
    IF v_gabriela_id IS NOT NULL AND p_xic9 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-GABRIELA-01') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-06-10 09:30:00', 'PED-V14-GABRIELA-01', v_gabriela_id, '2026-06-10 09:30:00', 'ENTREGUE', 349.00, 18.00, 0.00, 367.00, v_gabriela_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-06-10 09:30:00', v_ped, p_xic9,  3, 48.00, 144.00, 0),
        ('2026-06-10 09:30:00', v_ped, p_xic10, 4, 35.00, 140.00, 0),
        ('2026-06-10 09:30:00', v_ped, p_bwl1,  1, 65.00,  65.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-06-10 09:30:00', v_ped, 'CARTAO', v_gabriela_card, 367.00);
    END IF;

    IF v_gabriela_id IS NOT NULL AND p_xic11 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-GABRIELA-02') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-08-22 15:10:00', 'PED-V14-GABRIELA-02', v_gabriela_id, '2026-08-22 15:10:00', 'ENTREGUE', 274.00, 18.00, 0.00, 292.00, v_gabriela_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-08-22 15:10:00', v_ped, p_xic11, 2, 62.00, 124.00, 0),
        ('2026-08-22 15:10:00', v_ped, p_xic12, 2, 75.00, 150.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-08-22 15:10:00', v_ped, 'CARTAO', v_gabriela_card, 292.00);
    END IF;

    IF v_gabriela_id IS NOT NULL AND p_xic10 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-GABRIELA-03') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-10-14 10:45:00', 'PED-V14-GABRIELA-03', v_gabriela_id, '2026-10-14 10:45:00', 'ENTREGUE', 178.00, 18.00, 0.00, 196.00, v_gabriela_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-10-14 10:45:00', v_ped, p_xic10, 2, 35.00,  70.00, 0),
        ('2026-10-14 10:45:00', v_ped, p_prt6,  2, 54.00, 108.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-10-14 10:45:00', v_ped, 'CARTAO', v_gabriela_card, 196.00);
    END IF;

    -- =========================================================================
    -- 5. HISTÓRICO DE COMPRAS DA HELENA (Foco: Vasos Esculturais & Decoração)
    -- =========================================================================
    IF v_helena_id IS NOT NULL AND p_vas16 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-HELENA-01') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-05-24 14:20:00', 'PED-V14-HELENA-01', v_helena_id, '2026-05-24 14:20:00', 'ENTREGUE', 630.00, 28.00, 0.00, 658.00, v_helena_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-05-24 14:20:00', v_ped, p_vas16, 2, 195.00, 390.00, 0),
        ('2026-05-24 14:20:00', v_ped, p_vas13, 2, 120.00, 240.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-05-24 14:20:00', v_ped, 'CARTAO', v_helena_card, 658.00);
    END IF;

    IF v_helena_id IS NOT NULL AND p_vas14 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-HELENA-02') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-07-15 17:00:00', 'PED-V14-HELENA-02', v_helena_id, '2026-07-15 17:00:00', 'ENTREGUE', 451.00, 25.00, 0.00, 476.00, v_helena_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-07-15 17:00:00', v_ped, p_vas14, 2, 98.00, 196.00, 0),
        ('2026-07-15 17:00:00', v_ped, p_vas15, 3, 85.00, 255.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-07-15 17:00:00', v_ped, 'CARTAO', v_helena_card, 476.00);
    END IF;

    -- Pedido em EM TROCA (troca parcial já solicitada) para demonstração no Painel Admin
    IF v_helena_id IS NOT NULL AND p_vas13 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-HELENA-03') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-10-28 11:15:00', 'PED-V14-HELENA-03', v_helena_id, '2026-10-28 11:15:00', 'EM TROCA', 235.00, 22.00, 0.00, 257.00, v_helena_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-10-28 11:15:00', v_ped, p_vas13, 1, 120.00, 120.00, 1),
        ('2026-10-28 11:15:00', v_ped, p_bwl4,  1, 115.00, 115.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-10-28 11:15:00', v_ped, 'CARTAO', v_helena_card, 257.00);
    END IF;

    -- Pedido em TROCA AUTORIZADA (notificação ativa para Helena e pronto para recebimento pelo Admin)
    IF v_helena_id IS NOT NULL AND p_vas15 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-HELENA-04') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-11-02 16:40:00', 'PED-V14-HELENA-04', v_helena_id, '2026-11-02 16:40:00', 'TROCA AUTORIZADA', 85.00, 18.00, 0.00, 103.00, v_helena_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-11-02 16:40:00', v_ped, p_vas15, 1, 85.00, 85.00, 1);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-11-02 16:40:00', v_ped, 'CARTAO', v_helena_card, 103.00);
    END IF;

    -- =========================================================================
    -- 6. HISTÓRICO DE COMPRAS DO RAFAEL (Foco: Travessas de Forno & Pratos)
    -- =========================================================================
    IF v_rafael_id IS NOT NULL AND p_trv17 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-RAFAEL-01') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-06-25 19:00:00', 'PED-V14-RAFAEL-01', v_rafael_id, '2026-06-25 19:00:00', 'ENTREGUE', 582.00, 26.00, 0.00, 608.00, v_rafael_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-06-25 19:00:00', v_ped, p_trv17, 2, 135.00, 270.00, 0),
        ('2026-06-25 19:00:00', v_ped, p_prt5,  4,  78.00, 312.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-06-25 19:00:00', v_ped, 'CARTAO', v_rafael_card, 608.00);
    END IF;

    IF v_rafael_id IS NOT NULL AND p_trv18 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-RAFAEL-02') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-08-05 20:30:00', 'PED-V14-RAFAEL-02', v_rafael_id, '2026-08-05 20:30:00', 'ENTREGUE', 670.00, 28.00, 0.00, 698.00, v_rafael_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-08-05 20:30:00', v_ped, p_trv18, 2, 110.00, 220.00, 0),
        ('2026-08-05 20:30:00', v_ped, p_prt7,  4,  92.00, 368.00, 0),
        ('2026-08-05 20:30:00', v_ped, p_trv20, 1,  82.00,  82.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-08-05 20:30:00', v_ped, 'CARTAO', v_rafael_card, 698.00);
    END IF;

    IF v_rafael_id IS NOT NULL AND p_trv19 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-RAFAEL-03') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-10-18 18:15:00', 'PED-V14-RAFAEL-03', v_rafael_id, '2026-10-18 18:15:00', 'ENTREGUE', 376.00, 24.00, 0.00, 400.00, v_rafael_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-10-18 18:15:00', v_ped, p_trv19, 2, 99.00, 198.00, 0),
        ('2026-10-18 18:15:00', v_ped, p_bwl2,  2, 89.00, 178.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-10-18 18:15:00', v_ped, 'CARTAO', v_rafael_card, 400.00);
    END IF;

    -- Pedido EM TRANSPORTE (pronto para confirmação de entrega no painel admin)
    IF v_rafael_id IS NOT NULL AND p_trv17 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-RAFAEL-04') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-11-05 13:00:00', 'PED-V14-RAFAEL-04', v_rafael_id, '2026-11-05 13:00:00', 'EM TRANSPORTE', 311.00, 22.00, 0.00, 333.00, v_rafael_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-11-05 13:00:00', v_ped, p_trv17, 1, 135.00, 135.00, 0),
        ('2026-11-05 13:00:00', v_ped, p_prt8,  4,  44.00, 176.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-11-05 13:00:00', v_ped, 'CARTAO', v_rafael_card, 333.00);
    END IF;

    -- Pedido APROVADA (pronto para despacho no painel admin)
    IF v_rafael_id IS NOT NULL AND p_trv20 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-RAFAEL-05') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-11-08 09:50:00', 'PED-V14-RAFAEL-05', v_rafael_id, '2026-11-08 09:50:00', 'APROVADA', 164.00, 18.00, 0.00, 182.00, v_rafael_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-11-08 09:50:00', v_ped, p_trv20, 2, 82.00, 164.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-11-08 09:50:00', v_ped, 'CARTAO', v_rafael_card, 182.00);
    END IF;

    -- =========================================================================
    -- 7. ENRIQUECIMENTO DO HISTÓRICO DA BEATRIZ (Foco: Mesa Posta & Pratos)
    -- =========================================================================
    IF v_beatriz_id IS NOT NULL AND p_prt7 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-BEATRIZ-01') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-07-08 15:40:00', 'PED-V14-BEATRIZ-01', v_beatriz_id, '2026-07-08 15:40:00', 'ENTREGUE', 748.00, 25.00, 0.00, 773.00, v_beatriz_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-07-08 15:40:00', v_ped, p_prt7,  4, 92.00, 368.00, 0),
        ('2026-07-08 15:40:00', v_ped, p_prt6,  4, 54.00, 216.00, 0),
        ('2026-07-08 15:40:00', v_ped, p_trv20, 2, 82.00, 164.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-07-08 15:40:00', v_ped, 'CARTAO', v_beatriz_card, 773.00);
    END IF;

    IF v_beatriz_id IS NOT NULL AND p_trv18 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-BEATRIZ-02') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-09-19 11:25:00', 'PED-V14-BEATRIZ-02', v_beatriz_id, '2026-09-19 11:25:00', 'ENTREGUE', 596.00, 25.00, 0.00, 621.00, v_beatriz_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-09-19 11:25:00', v_ped, p_trv18, 2, 110.00, 220.00, 0),
        ('2026-09-19 11:25:00', v_ped, p_trv19, 2,  99.00, 198.00, 0),
        ('2026-09-19 11:25:00', v_ped, p_bwl2,  2,  89.00, 178.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-09-19 11:25:00', v_ped, 'CARTAO', v_beatriz_card, 621.00);
    END IF;

    IF v_beatriz_id IS NOT NULL AND p_prt8 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-V14-BEATRIZ-03') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-11-04 10:00:00', 'PED-V14-BEATRIZ-03', v_beatriz_id, '2026-11-04 10:00:00', 'TROCADO', 88.00, 18.00, 0.00, 106.00, v_beatriz_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-11-04 10:00:00', v_ped, p_prt8, 2, 44.00, 88.00, 2);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-11-04 10:00:00', v_ped, 'CARTAO', v_beatriz_card, 106.00);
    END IF;

    -- =========================================================================
    -- 8. CUPONS PROMOCIONAIS E CUPONS DE TROCA VINCULADOS PARA TESTES
    -- =========================================================================
    INSERT INTO cupons (data_cadastro, codigo, tipo, valor, ativo, cliente_id, data_validade)
    VALUES
    (NOW(), 'ATELIE15',          'PROMOCIONAL', 15.00, TRUE, NULL,          '2027-12-31'),
    (NOW(), 'CERAMICA30',        'PROMOCIONAL', 30.00, TRUE, NULL,          '2027-12-31'),
    (NOW(), 'TROCA-GABRIELA-35', 'TROCA',       35.00, TRUE, v_gabriela_id, '2027-12-31'),
    (NOW(), 'TROCA-RAFAEL-60',   'TROCA',       60.00, TRUE, v_rafael_id,   '2027-12-31'),
    (NOW(), 'TROCA-BEATRIZ-88',  'TROCA',       88.00, TRUE, v_beatriz_id,  '2027-12-31')
    ON CONFLICT (codigo) DO NOTHING;

    -- =========================================================================
    -- 9. FEEDBACKS DO CHATBOT IA PARA OS NOVOS PERFIS (Treinamento / Ajuste Fino)
    -- =========================================================================
    IF v_gabriela_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM chat_feedbacks WHERE cliente_id = v_gabriela_id) THEN
        INSERT INTO chat_feedbacks (data_cadastro, cliente_id, pergunta_usuario, resposta_bot, pecas_recomendadas, categoria_foco, avaliacao, comentario, incorporado_treinamento) VALUES
        ('2026-09-10 09:00:00', v_gabriela_id, 'Quero uma caneca artesanal nova para café coado',
         'Considerando sua coleção de xícaras rústicas, indico a Caneca Rústica Café & Mel e a Caneca Artesanal Cacau.',
         'Caneca Rústica Café & Mel, Caneca Artesanal Cacau', 'Xícaras', 'UTIL', 'Amei as opções de canecas!', TRUE),
        ('2026-09-18 16:30:00', v_gabriela_id, 'O que combina com meu cantinho do café?',
         'A Xícara de Chá Japonesa Shino e a Xícara de Café Espresso Rústica combinam perfeitamente.',
         'Xícara de Chá Japonesa Shino, Xícara de Café Espresso Rústica', 'Xícaras', 'UTIL', 'Perfeito para meu cantinho do café.', TRUE),
        ('2026-10-01 11:00:00', v_gabriela_id, 'Alguma sugestão para minha mesa de manhã?',
         'Separei o Vaso Ânfora Escultural para centro de mesa.',
         'Vaso Ânfora Escultural', 'Vasos', 'NAO_UTIL', 'Prefiro xícaras, canecas e pratos de sobremesa.', TRUE);
    END IF;

    IF v_helena_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM chat_feedbacks WHERE cliente_id = v_helena_id) THEN
        INSERT INTO chat_feedbacks (data_cadastro, cliente_id, pergunta_usuario, resposta_bot, pecas_recomendadas, categoria_foco, avaliacao, comentario, incorporado_treinamento) VALUES
        ('2026-08-15 14:00:00', v_helena_id, 'Preciso de vasos artesanais para um projeto de sala minimalista',
         'Com base no seu estilo botânico e minimalista, recomendo o Vaso Ânfora Escultural e o Vaso Solitário Areia & Cal.',
         'Vaso Ânfora Escultural, Vaso Solitário Areia & Cal', 'Vasos', 'UTIL', 'Textura incrível para projetos de interiores!', TRUE),
        ('2026-09-20 17:15:00', v_helena_id, 'Quais cachepôs combinam com plantas pendentes?',
         'O Cachepô Redondo Salmão Suave e o Vaso Orgânico Terracota Crua valorizam folhagens naturais.',
         'Cachepô Redondo Salmão Suave, Vaso Orgânico Terracota Crua', 'Vasos', 'UTIL', 'Ótima curadoria botânica.', TRUE),
        ('2026-10-03 10:20:00', v_helena_id, 'Sugestão de peça destaque para aparador',
         'Indico a Travessa Retangular Fornada.',
         'Travessa Retangular Fornada', 'Travessas', 'NAO_UTIL', 'Para aparador prefiro vasos esculturais.', TRUE);
    END IF;

    IF v_rafael_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM chat_feedbacks WHERE cliente_id = v_rafael_id) THEN
        INSERT INTO chat_feedbacks (data_cadastro, cliente_id, pergunta_usuario, resposta_bot, pecas_recomendadas, categoria_foco, avaliacao, comentario, incorporado_treinamento) VALUES
        ('2026-08-20 19:45:00', v_rafael_id, 'Quero travessas que possam ir direto do forno para a mesa',
         'Para o seu perfil de chef anfitrião, recomendo a Travessa Retangular Fornada e a Travessa Oval Cerâmica Tabaco.',
         'Travessa Retangular Fornada, Travessa Oval Cerâmica Tabaco', 'Travessas', 'UTIL', 'Excelentes para assados e servir quente!', TRUE),
        ('2026-09-25 21:00:00', v_rafael_id, 'Pratos artesanais para empratamento de massas e risotos',
         'O Prato Fundo Esmalte Turquesa e o Prato Raso Argila Arenito realçam muito o empratamento.',
         'Prato Fundo Esmalte Turquesa, Prato Raso Argila Arenito', 'Pratos', 'UTIL', 'Acabamento perfeito para jantar.', TRUE),
        ('2026-10-06 12:10:00', v_rafael_id, 'Peças para receber amigos no jantar',
         'Sugiro a Xícara de Café Espresso Rústica.',
         'Xícara de Café Espresso Rústica', 'Xícaras', 'NAO_UTIL', 'Para o jantar prefiro travessas, petisqueiras e pratos.', TRUE);
    END IF;

    IF v_beatriz_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM chat_feedbacks WHERE cliente_id = v_beatriz_id) THEN
        INSERT INTO chat_feedbacks (data_cadastro, cliente_id, pergunta_usuario, resposta_bot, pecas_recomendadas, categoria_foco, avaliacao, comentario, incorporado_treinamento) VALUES
        ('2026-09-22 15:00:00', v_beatriz_id, 'Quero montar uma mesa posta vibrante para receber amigos',
         'Combine o Prato Fundo Esmalte Turquesa com a Petisqueira Tripla Artesanal e o Prato de Servir Redondo Rústico.',
         'Prato Fundo Esmalte Turquesa, Petisqueira Tripla Artesanal, Prato de Servir Redondo Rústico', 'Pratos', 'UTIL', 'Ficou linda a combinação na mesa!', TRUE);
    END IF;

    -- =========================================================================
    -- 10. GARANTIA DE ESTOQUE SAUDÁVEL PARA TESTES NAS 20 PEÇAS DO CATÁLOGO
    -- =========================================================================
    UPDATE pecas
    SET estoque = 15
    WHERE sku LIKE 'CER-%' AND (estoque IS NULL OR estoque < 15);
END $$;
