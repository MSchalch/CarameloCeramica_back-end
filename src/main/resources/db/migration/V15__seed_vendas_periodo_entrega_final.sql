-- =================================================================================
-- Migration V15: Vendas ENTREGUE distribuídas no período 10/11/2025 a 15/03/2026
-- (Exigido na Seção 7 do roteiro de Entrega Final - Gráfico de Análise)
-- + Cupom de troca livre para demonstração de compra com novo cliente (Seção 5)
-- Totalmente idempotente e resiliente a IDs (busca peças por SKU e clientes por email)
-- =================================================================================

DO $$
DECLARE
    v_marina_id BIGINT;
    v_lucas_id BIGINT;
    v_beatriz_id BIGINT;

    v_marina_end BIGINT;
    v_lucas_end BIGINT;
    v_beatriz_end BIGINT;

    v_marina_card BIGINT;
    v_lucas_card BIGINT;
    v_beatriz_card BIGINT;

    p_bwl1 BIGINT; -- Bowl Terracota Rústico (65.00)
    p_bwl2 BIGINT; -- Tigela Orgânica Verde Folha (89.00)
    p_bwl4 BIGINT; -- Bowl Profundo Argila Shino (115.00)
    p_prt5 BIGINT; -- Prato Raso Argila Arenito (78.00)
    p_prt6 BIGINT; -- Prato de Sobremesa Terracota (54.00)
    p_prt7 BIGINT; -- Prato Fundo Esmalte Turquesa (92.00)
    p_xic9 BIGINT; -- Caneca Artesanal Cacau (48.00)
    p_xic11 BIGINT; -- Caneca Rústica Café & Mel (62.00)
    p_xic12 BIGINT; -- Xícara de Chá Japonesa Shino (75.00)
    p_vas13 BIGINT; -- Vaso Solitário Areia & Cal (120.00)
    p_vas14 BIGINT; -- Vaso Orgânico Terracota Crua (98.00)
    p_vas16 BIGINT; -- Vaso Ânfora Escultural (195.00)
    p_trv17 BIGINT; -- Travessa Retangular Fornada (135.00)
    p_trv18 BIGINT; -- Travessa Oval Cerâmica Tabaco (110.00)
    p_trv19 BIGINT; -- Prato de Servir Redondo Rústico (99.00)

    v_ped BIGINT;
BEGIN
    SELECT id INTO v_marina_id  FROM clientes WHERE email = 'marina.silva@email.com' LIMIT 1;
    SELECT id INTO v_lucas_id   FROM clientes WHERE email = 'lucas.mendes@email.com' LIMIT 1;
    SELECT id INTO v_beatriz_id FROM clientes WHERE email = 'beatriz.rocha@email.com' LIMIT 1;

    IF v_marina_id IS NULL THEN
        SELECT id INTO v_marina_id FROM clientes ORDER BY id LIMIT 1;
    END IF;
    IF v_lucas_id IS NULL THEN
        v_lucas_id := v_marina_id;
    END IF;
    IF v_beatriz_id IS NULL THEN
        v_beatriz_id := v_marina_id;
    END IF;

    SELECT id INTO v_marina_end  FROM enderecos WHERE cliente_id = v_marina_id LIMIT 1;
    SELECT id INTO v_lucas_end   FROM enderecos WHERE cliente_id = v_lucas_id LIMIT 1;
    SELECT id INTO v_beatriz_end FROM enderecos WHERE cliente_id = v_beatriz_id LIMIT 1;

    SELECT id INTO v_marina_card  FROM cartoes_credito WHERE cliente_id = v_marina_id LIMIT 1;
    SELECT id INTO v_lucas_card   FROM cartoes_credito WHERE cliente_id = v_lucas_id LIMIT 1;
    SELECT id INTO v_beatriz_card FROM cartoes_credito WHERE cliente_id = v_beatriz_id LIMIT 1;

    SELECT id INTO p_bwl1  FROM pecas WHERE sku = 'CER-BWL-001' LIMIT 1;
    SELECT id INTO p_bwl2  FROM pecas WHERE sku = 'CER-BWL-002' LIMIT 1;
    SELECT id INTO p_bwl4  FROM pecas WHERE sku = 'CER-BWL-004' LIMIT 1;
    SELECT id INTO p_prt5  FROM pecas WHERE sku = 'CER-PRT-005' LIMIT 1;
    SELECT id INTO p_prt6  FROM pecas WHERE sku = 'CER-PRT-006' LIMIT 1;
    SELECT id INTO p_prt7  FROM pecas WHERE sku = 'CER-PRT-007' LIMIT 1;
    SELECT id INTO p_xic9  FROM pecas WHERE sku = 'CER-XIC-009' LIMIT 1;
    SELECT id INTO p_xic11 FROM pecas WHERE sku = 'CER-XIC-011' LIMIT 1;
    SELECT id INTO p_xic12 FROM pecas WHERE sku = 'CER-XIC-012' LIMIT 1;
    SELECT id INTO p_vas13 FROM pecas WHERE sku = 'CER-VAS-013' LIMIT 1;
    SELECT id INTO p_vas14 FROM pecas WHERE sku = 'CER-VAS-014' LIMIT 1;
    SELECT id INTO p_vas16 FROM pecas WHERE sku = 'CER-VAS-016' LIMIT 1;
    SELECT id INTO p_trv17 FROM pecas WHERE sku = 'CER-TRV-017' LIMIT 1;
    SELECT id INTO p_trv18 FROM pecas WHERE sku = 'CER-TRV-018' LIMIT 1;
    SELECT id INTO p_trv19 FROM pecas WHERE sku = 'CER-TRV-019' LIMIT 1;

    -- 1. Novembro/2025 (18/11/2025 - ENTREGUE): Bowls (R$ 260,00) + Xícaras (R$ 192,00) + Pratos (R$ 234,00)
    IF v_marina_id IS NOT NULL AND p_bwl1 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202511-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2025-11-18 11:20:00', 'PED-FINAL-202511-001', v_marina_id, '2025-11-18 11:20:00', 'ENTREGUE', 686.00, 22.00, 0.00, 708.00, v_marina_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2025-11-18 11:20:00', v_ped, p_bwl1, 4, 65.00, 260.00, 0),
        ('2025-11-18 11:20:00', v_ped, p_xic9, 4, 48.00, 192.00, 0),
        ('2025-11-18 11:20:00', v_ped, p_prt5, 3, 78.00, 234.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2025-11-18 11:20:00', v_ped, 'CARTAO', v_marina_card, 708.00);
    END IF;

    -- 2. Novembro/2025 (26/11/2025 - ENTREGUE): Vasos (R$ 315,00) + Travessas (R$ 270,00)
    IF v_lucas_id IS NOT NULL AND p_vas13 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202511-002') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2025-11-26 16:40:00', 'PED-FINAL-202511-002', v_lucas_id, '2025-11-26 16:40:00', 'ENTREGUE', 585.00, 25.00, 0.00, 610.00, v_lucas_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2025-11-26 16:40:00', v_ped, p_vas13, 1, 120.00, 120.00, 0),
        ('2025-11-26 16:40:00', v_ped, p_vas16, 1, 195.00, 195.00, 0),
        ('2025-11-26 16:40:00', v_ped, p_trv17, 2, 135.00, 270.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2025-11-26 16:40:00', v_ped, 'CARTAO', v_lucas_card, 610.00);
    END IF;

    -- 3. Dezembro/2025 (14/12/2025 - ENTREGUE - Pico de Natal): Pratos (R$ 460,00) + Travessas (R$ 440,00) + Bowls (R$ 345,00) + Xícaras (R$ 310,00) + Vasos (R$ 390,00)
    IF v_beatriz_id IS NOT NULL AND p_prt7 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202512-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2025-12-14 14:15:00', 'PED-FINAL-202512-001', v_beatriz_id, '2025-12-14 14:15:00', 'ENTREGUE', 1245.00, 30.00, 0.00, 1275.00, v_beatriz_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2025-12-14 14:15:00', v_ped, p_prt7,  5,  92.00, 460.00, 0),
        ('2025-12-14 14:15:00', v_ped, p_trv18, 4, 110.00, 440.00, 0),
        ('2025-12-14 14:15:00', v_ped, p_bwl4,  3, 115.00, 345.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2025-12-14 14:15:00', v_ped, 'CARTAO', v_beatriz_card, 1275.00);
    END IF;

    IF v_marina_id IS NOT NULL AND p_xic11 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202512-002') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2025-12-20 18:00:00', 'PED-FINAL-202512-002', v_marina_id, '2025-12-20 18:00:00', 'ENTREGUE', 700.00, 25.00, 0.00, 725.00, v_marina_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2025-12-20 18:00:00', v_ped, p_xic11, 5,  62.00, 310.00, 0),
        ('2025-12-20 18:00:00', v_ped, p_vas16, 2, 195.00, 390.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2025-12-20 18:00:00', v_ped, 'CARTAO', v_marina_card, 725.00);
    END IF;

    -- 4. Janeiro/2026 (19/01/2026 - ENTREGUE): Bowls (R$ 267,00) + Pratos (R$ 216,00) + Vasos (R$ 294,00) + Xícaras (R$ 225,00) + Travessas (R$ 198,00)
    IF v_lucas_id IS NOT NULL AND p_vas14 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202601-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-01-19 10:30:00', 'PED-FINAL-202601-001', v_lucas_id, '2026-01-19 10:30:00', 'ENTREGUE', 708.00, 25.00, 0.00, 733.00, v_lucas_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-01-19 10:30:00', v_ped, p_vas14, 3, 98.00, 294.00, 0),
        ('2026-01-19 10:30:00', v_ped, p_prt6,  4, 54.00, 216.00, 0),
        ('2026-01-19 10:30:00', v_ped, p_trv19, 2, 99.00, 198.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-01-19 10:30:00', v_ped, 'CARTAO', v_lucas_card, 733.00);
    END IF;

    IF v_marina_id IS NOT NULL AND p_bwl2 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202601-002') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-01-25 15:00:00', 'PED-FINAL-202601-002', v_marina_id, '2026-01-25 15:00:00', 'ENTREGUE', 492.00, 20.00, 0.00, 512.00, v_marina_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-01-25 15:00:00', v_ped, p_bwl2,  3, 89.00, 267.00, 0),
        ('2026-01-25 15:00:00', v_ped, p_xic12, 3, 75.00, 225.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-01-25 15:00:00', v_ped, 'CARTAO', v_marina_card, 512.00);
    END IF;

    -- 5. Fevereiro/2026 (17/02/2026 - ENTREGUE): Bowls (R$ 390,00) + Pratos (R$ 312,00) + Travessas (R$ 405,00) + Vasos (R$ 240,00) + Xícaras (R$ 240,00)
    IF v_beatriz_id IS NOT NULL AND p_trv17 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202602-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-02-17 11:45:00', 'PED-FINAL-202602-001', v_beatriz_id, '2026-02-17 11:45:00', 'ENTREGUE', 957.00, 28.00, 0.00, 985.00, v_beatriz_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-02-17 11:45:00', v_ped, p_trv17, 3, 135.00, 405.00, 0),
        ('2026-02-17 11:45:00', v_ped, p_prt5,  4,  78.00, 312.00, 0),
        ('2026-02-17 11:45:00', v_ped, p_vas13, 2, 120.00, 240.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-02-17 11:45:00', v_ped, 'CARTAO', v_beatriz_card, 985.00);
    END IF;

    IF v_marina_id IS NOT NULL AND p_bwl1 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202602-002') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-02-22 17:10:00', 'PED-FINAL-202602-002', v_marina_id, '2026-02-22 17:10:00', 'ENTREGUE', 630.00, 22.00, 0.00, 652.00, v_marina_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-02-22 17:10:00', v_ped, p_bwl1, 6, 65.00, 390.00, 0),
        ('2026-02-22 17:10:00', v_ped, p_xic9, 5, 48.00, 240.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-02-22 17:10:00', v_ped, 'CARTAO', v_marina_card, 652.00);
    END IF;

    -- 6. Março/2026 (09/03/2026 - ENTREGUE, dentro de até 15/03/2026): Bowls (R$ 230,00) + Pratos (R$ 368,00) + Travessas (R$ 220,00) + Vasos (R$ 195,00) + Xícaras (R$ 186,00)
    IF v_lucas_id IS NOT NULL AND p_prt7 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202603-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-03-09 13:20:00', 'PED-FINAL-202603-001', v_lucas_id, '2026-03-09 13:20:00', 'ENTREGUE', 783.00, 26.00, 0.00, 809.00, v_lucas_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-03-09 13:20:00', v_ped, p_prt7,  4,  92.00, 368.00, 0),
        ('2026-03-09 13:20:00', v_ped, p_trv18, 2, 110.00, 220.00, 0),
        ('2026-03-09 13:20:00', v_ped, p_vas16, 1, 195.00, 195.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-03-09 13:20:00', v_ped, 'CARTAO', v_lucas_card, 809.00);
    END IF;

    IF v_marina_id IS NOT NULL AND p_bwl4 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-FINAL-202603-002') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-03-12 09:40:00', 'PED-FINAL-202603-002', v_marina_id, '2026-03-12 09:40:00', 'ENTREGUE', 416.00, 20.00, 0.00, 436.00, v_marina_end)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-03-12 09:40:00', v_ped, p_bwl4,  2, 115.00, 230.00, 0),
        ('2026-03-12 09:40:00', v_ped, p_xic11, 3,  62.00, 186.00, 0);

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago)
        VALUES ('2026-03-12 09:40:00', v_ped, 'CARTAO', v_marina_card, 436.00);
    END IF;

    -- 7. Cupom de troca livre (sem cliente_id fixo) para a demonstração da Seção 5 (cliente recém-cadastrado)
    INSERT INTO cupons (data_cadastro, codigo, tipo, valor, ativo, cliente_id, data_validade)
    VALUES (NOW(), 'TROCA-ENTREGA-50', 'TROCA', 50.00, TRUE, NULL, '2027-12-31')
    ON CONFLICT (codigo) DO NOTHING;
END $$;
