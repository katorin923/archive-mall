import os

from dotenv import load_dotenv
from openai import OpenAI  # DeepSeek 兼容这个客户端的对话接口。

load_dotenv()  # 将 .env 中的配置加载到环境变量里，供下面的 os.environ 和 os.getenv 读取。

# 创建 DeepSeek 客户端，后面的 call_deepseek() 会用它发出请求。
deepseek = OpenAI(
    api_key=os.environ["DEEPSEEK_API_KEY"],  # 按变量名取出密钥，供服务端验证身份。
    base_url="https://api.deepseek.com",  # 把客户端的请求发往 DeepSeek 官方接口。
)


# messages 是这次要发给模型的对话记录。tools 是可选的工具说明，省略时默认取 None。
def call_deepseek(messages, tools=None):
    """发送本轮 messages 并返回第一条助手消息。提供 tools 时，消息中可能带有待执行的工具调用。"""
    # create() 在这里实际发送一次 API 请求，把 DeepSeek 的完整响应存进 response。
    response = deepseek.chat.completions.create(
        model=os.getenv("DEEPSEEK_MODEL", "deepseek-flash"),  # 选择处理这次请求的模型。
        messages=messages,  # 把当前已有的对话记录交给模型。
        tools=tools,  # 允许模型继续查询时传 TOOLS，到轮数上限收尾时省略。
        extra_body={"thinking": {"type": "disabled"}},  # 给 DeepSeek 的额外设置，本例使用非思考模式。
    )
    # choices 是候选回复列表。[0] 取第一条，.message 取出这条回复，交回 ask()。
    return response.choices[0].message
