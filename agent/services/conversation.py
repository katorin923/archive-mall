import json
from .deepseek_client import call_deepseek
from .product_tools import ALLOWED_TOOLS, TOOLS

# 一次提问的主流程。question 接收终端输入的文字，-> str 表示把回答文字返回给调用方。
def ask(question: str) -> str:
    """回答终端传入的 question。模型请求查商品时，先执行本地工具，再把查询结果交回模型生成答复。"""
    # messages 按先后顺序保存对话。每条消息用 role 标明来源或用途，content 保存正文。
    messages = [
        # system 消息设定助手的任务，要求它查询商品后根据结果回答。
        {"role": "system", "content": "你是商城商品助手。回答商品问题前先查询，按查询结果回答。查不到就如实说明。调用工具后可再调用工具。"},
        # user 消息放用户原话，同一次提问的后续轮次都能看到它。
        {"role": "user", "content": question},
    ]
    max_tool_rounds = 5
    round_number = 0
    while round_number < max_tool_rounds:
        round_number += 1
        reply = call_deepseek(messages, TOOLS)
        calls = reply.tool_calls or []
        print(f"第 {round_number} 次模型回复，工具调用 {len(calls)} 次")
        if not calls:
            return reply.content or "系统繁忙"

        # 走到这里说明模型请求了工具。先把这条请求加进对话，稍后再紧跟它的执行结果。
        messages.append(reply)
        # 先把这一条回复里的工具全部执行完，再让模型看结果。
        for call in calls:
            # 用模型给出的工具名查白名单，得到这一项调用对应的本地函数。
            function = ALLOWED_TOOLS.get(call.function.name)
            if function is None:  # .get() 找不到这个名字时会返回 None。
                raise ValueError(f"工具 {call.function.name} 未在白名单中。")  # 停止执行，并指出被拒绝的名字。
            # 模型传回的是 JSON 文本 '{"keyword":"机械键盘"}'。loads() 把它变成 Python 字典。
            arguments = json.loads(call.function.arguments)
            # ** 把字典按参数名展开。例如商品查询工具会收到 keyword 和 max_price。
            result = function(**arguments)
            # 写回这一个调用的结果，下一轮模型请求会收到本轮的所有结果。
            messages.append({
                "role": "tool",  # 标记这条消息来自本地工具。
                "tool_call_id": call.id,  # 用相同的调用编号，让模型知道这份结果回答的是哪一次调用。
                "content": json.dumps(result, ensure_ascii=False),  # 将本次工具结果转成 JSON 文本，保留可读的中文。
            })

    # 只有连续多轮都请求了工具才会走到这里，把最后一轮结果也交给模型。
    print("已达到工具轮数上限，最后一次请求只生成回答。")
    return call_deepseek(messages).content or ""
