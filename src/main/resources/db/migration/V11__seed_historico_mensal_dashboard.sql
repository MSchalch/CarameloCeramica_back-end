-- V11: Massa de dados distribuída em diferentes meses (05/2026 a 10/2026) e diferentes status
-- Atende ao Item 5 da atividade de Análise de Vendas: Gráfico de Linhas por Categoria

DO $$
DECLARE
    v_cliente_id BIGINT;
    v_endereco_id BIGINT;
    v_cartao_id BIGINT;
    v_ped BIGINT;
BEGIN
    SELECT id INTO v_cliente_id FROM clientes ORDER BY id LIMIT 1;
    SELECT id INTO v_endereco_id FROM enderecos WHERE cliente_id = v_cliente_id LIMIT 1;
    SELECT id INTO v_cartao_id FROM cartoes_credito WHERE cliente_id = v_cliente_id LIMIT 1;

    -- 1. Maio/2026 (ENTREGUE): Bowls (R$ 156,00) + Xícaras (R$ 144,00) + Pratos (R$ 234,00)
    IF NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-HIST-202605-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-05-15 11:00:00', 'PED-HIST-202605-001', v_cliente_id, '2026-05-15 11:00:00', 'ENTREGUE', 534.00, 20.00, 0.00, 554.00, v_endereco_id)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-05-15 11:00:00', v_ped, 1, 4, 39.00, 156.00, 0),  -- Bowls
        ('2026-05-15 11:00:00', v_ped, 10, 3, 48.00, 144.00, 0), -- Xícaras
        ('2026-05-15 11:00:00', v_ped, 6, 3, 78.00, 234.00, 0);  -- Pratos

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
        ('2026-05-15 11:00:00', v_ped, 'CARTAO', v_cartao_id, 554.00);
    END IF;

    -- 2. Junho/2026 (ENTREGUE): Vasos (R$ 240,00) + Travessas (R$ 270,00) + Bowls (R$ 195,00)
    IF NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-HIST-202606-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-06-18 14:30:00', 'PED-HIST-202606-001', v_cliente_id, '2026-06-18 14:30:00', 'ENTREGUE', 705.00, 25.00, 0.00, 730.00, v_endereco_id)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-06-18 14:30:00', v_ped, 14, 2, 120.00, 240.00, 0), -- Vasos
        ('2026-06-18 14:30:00', v_ped, 18, 2, 135.00, 270.00, 0), -- Travessas
        ('2026-06-18 14:30:00', v_ped, 2, 3, 65.00, 195.00, 0);   -- Bowls

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
        ('2026-06-18 14:30:00', v_ped, 'CARTAO', v_cartao_id, 730.00);
    END IF;

    -- 3. Julho/2026 (ENTREGUE): Pratos (R$ 368,00) + Xícaras (R$ 248,00) + Vasos (R$ 196,00)
    IF NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-HIST-202607-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-07-20 16:00:00', 'PED-HIST-202607-001', v_cliente_id, '2026-07-20 16:00:00', 'ENTREGUE', 812.00, 25.00, 0.00, 837.00, v_endereco_id)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-07-20 16:00:00', v_ped, 8, 4, 92.00, 368.00, 0),  -- Pratos
        ('2026-07-20 16:00:00', v_ped, 12, 4, 62.00, 248.00, 0), -- Xícaras
        ('2026-07-20 16:00:00', v_ped, 15, 2, 98.00, 196.00, 0); -- Vasos

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
        ('2026-07-20 16:00:00', v_ped, 'CARTAO', v_cartao_id, 837.00);
    END IF;

    -- 4. Agosto/2026 (ENTREGUE): Bowls (R$ 267,00) + Travessas (R$ 330,00) + Pratos (R$ 162,00)
    IF NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-HIST-202608-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-08-12 10:20:00', 'PED-HIST-202608-001', v_cliente_id, '2026-08-12 10:20:00', 'ENTREGUE', 759.00, 25.00, 0.00, 784.00, v_endereco_id)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-08-12 10:20:00', v_ped, 3, 3, 89.00, 267.00, 0),  -- Bowls
        ('2026-08-12 10:20:00', v_ped, 19, 3, 110.00, 330.00, 0), -- Travessas
        ('2026-08-12 10:20:00', v_ped, 7, 3, 54.00, 162.00, 0);  -- Pratos

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
        ('2026-08-12 10:20:00', v_ped, 'CARTAO', v_cartao_id, 784.00);
    END IF;

    -- 5. Outubro/2026 (ENTREGUE): Bowls (R$ 116,00) + Xícaras (R$ 140,00) + Vasos (R$ 240,00)
    IF NOT EXISTS (SELECT 1 FROM pedidos WHERE codigo_pedido = 'PED-HIST-202610-001') THEN
        INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
        VALUES ('2026-10-05 11:30:00', 'PED-HIST-202610-001', v_cliente_id, '2026-10-05 11:30:00', 'ENTREGUE', 496.00, 20.00, 0.00, 516.00, v_endereco_id)
        RETURNING id INTO v_ped;

        INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total, quantidade_troca) VALUES
        ('2026-10-05 11:30:00', v_ped, 4, 2, 58.00, 116.00, 0),  -- Bowls
        ('2026-10-05 11:30:00', v_ped, 11, 4, 35.00, 140.00, 0), -- Xícaras
        ('2026-10-05 11:30:00', v_ped, 14, 2, 120.00, 240.00, 0); -- Vasos

        INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
        ('2026-10-05 11:30:00', v_ped, 'CARTAO', v_cartao_id, 516.00);
    END IF;
END $$;
