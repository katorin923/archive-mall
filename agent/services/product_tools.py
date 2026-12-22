import json
import math
import os
import re
from datetime import datetime
from zoneinfo import ZoneInfo
from urllib.parse import urlencode
from urllib.request import urlopen

from dotenv import load_dotenv
from pymongo import MongoClient

load_dotenv()

# 和后端使用同一库存模式。旧目录仍可直接从 MongoDB 单独运行。
inventory_mode = os.getenv("MALL_INVENTORY_MODE", "legacy")
if inventory_mode not in ("legacy", "sql"):
    raise ValueError("MALL_INVENTORY_MODE 只支持 legacy 或 sql。")
if inventory_mode == "legacy":
    mongo = MongoClient(os.getenv("MONGODB_URI", "mongodb://127.0.0.1:27017/mall_demo"), serverSelectionTimeoutMS=5000)
    products = mongo.get_default_database()["products"]
catalog_url = os.getenv("MALL_BACKEND_URL", "http://127.0.0.1:8080").rstrip("/")


def search_products(keyword: str, sort: str = "default", min_price: float | None = None,
                    max_price: float | None = None, limit: int | None = None) -> dict:
    """按名称和价格筛选商品，返回匹配总数、实际返回数和商品列表。省略 limit 时返回全部。"""
    # 先检查类型。若是字符串，再用 strip() 去掉首尾空白，检查剩下的内容是否为空。
    if not isinstance(keyword, str) or not keyword.strip():
        raise ValueError("请输入商品名称关键词。")  # 关键词无效就报错，这次查询在此停止。

    if sort not in ("default", "price_asc", "price_desc"):
        raise ValueError("排序方式必须是 default、price_asc 或 price_desc。")
    for bound in (min_price, max_price):
        if bound is not None and (type(bound) not in (int, float) or bound < 0
                                  or (isinstance(bound, float) and not math.isfinite(bound))):
            raise ValueError("价格必须是非负有限数字。")
    if min_price is not None and max_price is not None and min_price > max_price:
        raise ValueError("最低价不能高于最高价。")
    if limit is not None and (type(limit) is not int or limit < 0):
        raise ValueError("limit 必须是非负整数。")
    matches = []
    total = 0
    term = keyword.strip()
    if inventory_mode == "legacy":
        query = {"status": "listed", "deletedAt": None, "name": {"$regex": re.escape(term), "$options": "i"}}
        fields = {"_id": 0, "name": 1, "price": 1, "spec": 1}
        bounds = {}
        if min_price is not None:
            bounds["$gte"] = min_price
        if max_price is not None:
            bounds["$lte"] = max_price
        if bounds:
            query["price"] = bounds
        cursor = products.find(query, fields)
        if sort != "default":
            cursor = cursor.sort([("price", 1 if sort == "price_asc" else -1), ("_id", 1)])
        for item in cursor:
            total += 1
            if limit is None or len(matches) < limit:
                matches.append(item)

    else:
        page = 1
        catalog_sort = "RECOMMENDED" if sort == "default" else sort.upper()
        while True:
            query = urlencode({"q": term, "page": page, "pageSize": 50, "sort": catalog_sort})
            with urlopen(f"{catalog_url}/api/products/search?{query}", timeout=5) as response:
                result = json.load(response)
            # 目录也能匹配描述和品牌。本工具仅返回名称包含关键词的商品。
            for item in result["items"]:
                if min_price is not None and item["price"] < min_price:
                    continue
                if max_price is not None and item["price"] > max_price:
                    continue
                if term.casefold() in item["name"].casefold():
                    total += 1
                    if limit is None or len(matches) < limit:
                        matches.append({field: item[field] for field in ("name", "price", "spec") if field in item})
            if not result["items"] or page * 50 >= result["total"]:
                break
            page += 1
    return {"total": total, "count": len(matches), "items": matches}




# 这个字典是本地白名单。左边的 "search_products" 是模型会发来的名字，右边的 search_products 是函数本身。
# ask() 会用左边的名字取出右边的函数，再给函数传参数。
ALLOWED_TOOLS = {
    "search_products": search_products,
}

# TOOLS 是发给 DeepSeek 的工具说明列表。它让模型知道何时查商品，以及怎样填写参数。
TOOLS = [
    {
        "type": "function",  # 这一项工具是一个可请求调用的函数。
        "function": {  # 在这个字典里填写函数的名字、用途和参数格式。
            "name": "search_products",  # 与白名单左边的名字一致，模型会在调用请求中返回它。
            # 模型根据 description 判断这个工具能否回答用户的问题。
            "description": "按商品名称关键词查询商城，返回匹配总数 total、本次返回数 count 和商品列表 items。",
            "parameters": {  # 下面约定模型应该怎样组织函数参数。
                "type": "object",  # 参数整体是一组键值对，例如 {"keyword": "机械键盘"}。
                "properties": {  # 列出每个参数的名字、类型和含义。
                    "keyword": {  # 这个名字对应 search_products(keyword) 里的 keyword。
                        "type": "string",  # 关键词的值是一段文字。
                        "description": "商品名称中的关键词，例如“键盘”",  # 帮助模型从问题中提取关键词。
                    },
                    "sort": {
                        "type": "string",
                        "enum": ["default", "price_asc", "price_desc"],
                        "description": "便宜优先或找最低价用 price_asc，贵的优先或找最高价用 price_desc。",
                    },
                    "limit": {"type": "integer", "minimum": 0, "description": "最多返回几款。问最贵或最便宜的是哪一款时传 1，问前 N 款时传 N。浏览全部时省略，返回全部匹配项。"},
                    "min_price": {"type": "number", "minimum": 0, "description": "最低价格（元），含边界。"},
                    "max_price": {"type": "number", "minimum": 0, "description": "最高价格（元），含边界。"},
                },
                "required": ["keyword"],  # 调用时必须提供 keyword。
                "additionalProperties": False,  # 要求模型只提供 properties 中列出的参数。
            },
        },
    },
]
