uni.addInterceptor({
	/**
	 * 将旧版 uni-app Promise 的 [错误, 结果] 元组拆成标准的拒绝或成功结果。
	 * @param {*} res 被拦截 API 的返回值，同步调用的结果直接透传
	 */
	returnValue(res) {
		if (!(!!res && (typeof res === "object" || typeof res === "function") && typeof res.then ===
			"function")) {
			return res;
		}
		return new Promise((resolve, reject) => {
			res.then((res) => {
				if (!res) return resolve(res)
				return res[0] ? reject(res[0]) : resolve(res[1])
			});
		});
	},
});
