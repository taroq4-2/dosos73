import Foundation

enum Sources {
    struct Release: Decodable {
        struct Asset: Decodable { let browser_download_url: URL }
        let assets: [Asset]
    }
    struct Package: Decodable {
        struct Build: Decodable { let versionCode: Int }
        let packages: [Build]
    }
    static func choices(_ link: URL) async throws -> [URL] {
        let parts = link.pathComponents.filter { $0 != "/" }
        let host = link.host?.lowercased()
        if host == "github.com", parts.count >= 2 {
            let path: [String]
            if parts.count == 2 || (parts.count == 4 && parts[2] == "releases" && parts[3] == "latest") {
                path = ["latest"]
            } else if parts.count == 5 && parts[2] == "releases" && parts[3] == "tag" {
                path = ["tags",parts[4]]
            } else { return [link] }
            var api = URL(string:"https://api.github.com/repos")!
            for component in [parts[0], parts[1], "releases"] + path { api.appendPathComponent(component) }
            let result: Release = try await fetch(api)
            return result.assets.map(\.browser_download_url).filter { Input.url($0.absoluteString) != nil }
        }
        if host == "f-droid.org" || host == "www.f-droid.org", let idx = parts.firstIndex(of:"packages"), idx+1 < parts.count {
            let id = parts[idx+1]
            guard id.range(of:"^[A-Za-z0-9_.]+$",options:.regularExpression) != nil else { throw URLError(.badURL) }
            let result: Package = try await fetch(URL(string:"https://f-droid.org/api/v1/packages/")!.appendingPathComponent(id))
            return result.packages.sorted { $0.versionCode > $1.versionCode }.map {
                URL(string:"https://f-droid.org/repo/")!.appendingPathComponent("\(id)_\($0.versionCode).apk")
            }
        }
        return [link]
    }
    private static func fetch<T: Decodable>(_ url: URL) async throws -> T {
        let (data,response) = try await URLSession.shared.data(for:URLRequest(url:url,timeoutInterval:20))
        guard let http = response as? HTTPURLResponse, http.statusCode == 200 else { throw URLError(.badServerResponse) }
        return try JSONDecoder().decode(T.self,from:data)
    }
}

