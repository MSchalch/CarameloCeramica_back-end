-- V9: Seed de pedidos e itens históricos para visualização rica do Dashboard
-- Distribui vendas nas categorias: Bowls, Pratos, Xícaras, Vasos e Travessas

DO $$
DECLARE
    v_cliente_id BIGINT;
    v_endereco_id BIGINT;
    v_cartao_id BIGINT;
    v_ped1 BIGINT;
    v_ped2 BIGINT;
    v_ped3 BIGINT;
    v_ped4 BIGINT;
    v_ped5 BIGINT;
    v_ped6 BIGINT;
    v_ped7 BIGINT;
    v_ped8 BIGINT;
    v_ped9 BIGINT;
BEGIN
    SELECT id INTO v_cliente_id FROM clientes ORDER BY id LIMIT 1;
    SELECT id INTO v_endereco_id FROM enderecos WHERE cliente_id = v_cliente_id LIMIT 1;
    SELECT id INTO v_cartao_id FROM cartoes_credito WHERE cliente_id = v_cliente_id LIMIT 1;

    -- Pedido 1: 12/09/2026 - Xícaras e Bowls (Status: ENTREGUE)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-09-12 10:30:00', 'PED-DASH-20260912-001', v_cliente_id, '2026-09-12 10:30:00', 'ENTREGUE', 270.00, 25.00, 0.00, 295.00, v_endereco_id)
    RETURNING id INTO v_ped1;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-09-12 10:30:00', v_ped1, 10, 4, 48.00, 192.00), -- Caneca Artesanal Cacau (Xícaras)
    ('2026-09-12 10:30:00', v_ped1, 1, 2, 39.00, 78.00);   -- Bowl Rustico Terracota (Bowls)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-09-12 10:30:00', v_ped1, 'CARTAO', v_cartao_id, 295.00);

    -- Pedido 2: 16/09/2026 - Pratos e Bowls (Status: ENTREGUE)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-09-16 14:15:00', 'PED-DASH-20260916-002', v_cliente_id, '2026-09-16 14:15:00', 'ENTREGUE', 646.00, 30.00, 0.00, 676.00, v_endereco_id)
    RETURNING id INTO v_ped2;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-09-16 14:15:00', v_ped2, 6, 6, 78.00, 468.00), -- Prato Raso Argila Arenito (Pratos)
    ('2026-09-16 14:15:00', v_ped2, 3, 2, 89.00, 178.00); -- Tigela Orgânica Verde Folha (Bowls)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-09-16 14:15:00', v_ped2, 'CARTAO', v_cartao_id, 676.00);

    -- Pedido 3: 20/09/2026 - Vasos (Status: ENTREGUE)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-09-20 16:45:00', 'PED-DASH-20260920-003', v_cliente_id, '2026-09-20 16:45:00', 'ENTREGUE', 338.00, 21.00, 0.00, 359.00, v_endereco_id)
    RETURNING id INTO v_ped3;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-09-20 16:45:00', v_ped3, 14, 2, 120.00, 240.00), -- Vaso Solitário Areia & Cal (Vasos)
    ('2026-09-20 16:45:00', v_ped3, 15, 1, 98.00, 98.00);   -- Vaso Orgânico Terracota Crua (Vasos)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-09-20 16:45:00', v_ped3, 'CARTAO', v_cartao_id, 359.00);

    -- Pedido 4: 23/09/2026 - Travessas e Pratos (Status: ENTREGUE)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-09-23 11:20:00', 'PED-DASH-20260923-004', v_cliente_id, '2026-09-23 11:20:00', 'ENTREGUE', 638.00, 30.00, 0.00, 668.00, v_endereco_id)
    RETURNING id INTO v_ped4;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-09-23 11:20:00', v_ped4, 18, 2, 135.00, 270.00), -- Travessa Retangular Fornada (Travessas)
    ('2026-09-23 11:20:00', v_ped4, 8, 4, 92.00, 368.00);   -- Prato Fundo Esmalte Turquesa (Pratos)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-09-23 11:20:00', v_ped4, 'CARTAO', v_cartao_id, 668.00);

    -- Pedido 5: 26/09/2026 - Xícaras e Bowls (Status: ENTREGUE)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-09-26 18:00:00', 'PED-DASH-20260926-005', v_cliente_id, '2026-09-26 18:00:00', 'ENTREGUE', 567.00, 39.00, 0.00, 606.00, v_endereco_id)
    RETURNING id INTO v_ped5;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-09-26 18:00:00', v_ped5, 12, 6, 62.00, 372.00), -- Caneca Rústica Café & Mel (Xícaras)
    ('2026-09-26 18:00:00', v_ped5, 2, 3, 65.00, 195.00);  -- Bowl Terracota Rústico (Bowls)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-09-26 18:00:00', v_ped5, 'CARTAO', v_cartao_id, 606.00);

    -- Pedido 6: 29/09/2026 - Vasos, Travessas e Pratos (Status: EM TRANSPORTE)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-09-29 09:10:00', 'PED-DASH-20260929-006', v_cliente_id, '2026-09-29 09:10:00', 'EM TRANSPORTE', 691.00, 39.00, 0.00, 730.00, v_endereco_id)
    RETURNING id INTO v_ped6;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-09-29 09:10:00', v_ped6, 16, 3, 85.00, 255.00),  -- Cachepô Redondo Salmão Suave (Vasos)
    ('2026-09-29 09:10:00', v_ped6, 19, 2, 110.00, 220.00), -- Travessa Oval Cerâmica Tabaco (Travessas)
    ('2026-09-29 09:10:00', v_ped6, 7, 4, 54.00, 216.00);   -- Prato de Sobremesa Terracota (Pratos)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-09-29 09:10:00', v_ped6, 'CARTAO', v_cartao_id, 730.00);

    -- Pedido 7: 02/10/2026 - Travessas, Xícaras e Bowls (Status: PAGAMENTO APROVADO)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-10-02 15:40:00', 'PED-DASH-20261002-007', v_cliente_id, '2026-10-02 15:40:00', 'PAGAMENTO APROVADO', 512.00, 39.00, 0.00, 551.00, v_endereco_id)
    RETURNING id INTO v_ped7;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-10-02 15:40:00', v_ped7, 20, 2, 99.00, 198.00), -- Prato de Servir Redondo Rústico (Travessas)
    ('2026-10-02 15:40:00', v_ped7, 11, 4, 35.00, 140.00), -- Xícara de Café Espresso Rústica (Xícaras)
    ('2026-10-02 15:40:00', v_ped7, 4, 3, 58.00, 174.00);  -- Bowl Texturizado Areia (Bowls)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-10-02 15:40:00', v_ped7, 'CARTAO', v_cartao_id, 551.00);

    -- Pedido 8: 03/10/2026 - Pratos e Vasos (Status: EM PROCESSAMENTO)
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-10-03 17:20:00', 'PED-DASH-20261003-008', v_cliente_id, '2026-10-03 17:20:00', 'EM PROCESSAMENTO', 507.00, 27.00, 0.00, 534.00, v_endereco_id)
    RETURNING id INTO v_ped8;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-10-03 17:20:00', v_ped8, 6, 4, 78.00, 312.00),   -- Prato Raso Argila Arenito (Pratos)
    ('2026-10-03 17:20:00', v_ped8, 17, 1, 195.00, 195.00); -- Vaso Ânfora Escultural (Vasos)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-10-03 17:20:00', v_ped8, 'CARTAO', v_cartao_id, 534.00);

    -- Pedido 9: 18/09/2026 - Troca solicitada para registro de métricas de troca
    INSERT INTO pedidos (data_cadastro, codigo_pedido, cliente_id, data_pedido, status, valor_subtotal, valor_frete, valor_desconto, valor_total, endereco_entrega_id)
    VALUES ('2026-09-18 11:00:00', 'PED-DASH-20260918-009', v_cliente_id, '2026-09-18 11:00:00', 'TROCA SOLICITADA', 115.00, 15.00, 0.00, 130.00, v_endereco_id)
    RETURNING id INTO v_ped9;

    INSERT INTO pedido_itens (data_cadastro, pedido_id, peca_id, quantidade, valor_unitario, valor_total) VALUES
    ('2026-09-18 11:00:00', v_ped9, 5, 1, 115.00, 115.00); -- Bowl Profundo Argila Shino (Bowls)

    INSERT INTO pedido_pagamentos (data_cadastro, pedido_id, forma_pagamento, cartao_id, valor_pago) VALUES
    ('2026-09-18 11:00:00', v_ped9, 'CARTAO', v_cartao_id, 130.00);

END $$;
