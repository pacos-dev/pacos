package org.pacos.core.system.view;

import com.vaadin.flow.component.HasComponents;

import org.pacos.theme.PacosStyle;

public class Background{

    private Background() {
    }

    static void configure(HasComponents component, String location) {
        boolean daily = "wikimedia:picture-of-the-day".equals(location)
                || "https://bing.biturl.top/?resolution=1920x1080&format=image&index=0".equals(location);
        if ("img/wallpaper/signature.svg".equals(location) || "img/wallpaper/signature.jpeg".equals(location)) {
            location = "img/wallpaper/9.jpeg";
        }
        String fallback = daily ? "img/wallpaper/9.jpeg" : location;
        component.getElement().getStyle().set("background-image", "url(" + fallback + ")");
        component.getElement().executeJs("""
                const desktop = this;
                const previous = desktop.__pacosWallpaper;
                if (previous) previous();
                if (!$0) return;
                let active = true;
                let timer;
                const controller = new AbortController();
                let creditTimer;
                let currentImage;
                const credit = document.createElement('details');
                credit.style.cssText = 'position:absolute;right:12px;bottom:48px;z-index:1;background:rgba(0,0,0,.45);color:white;padding:3px 6px;border-radius:4px;font-size:11px;line-height:1.4;max-width:60%;';
                const summary = document.createElement('summary');
                summary.textContent = 'Photo credits';
                summary.style.cursor = 'pointer';
                const content = document.createElement('div');
                content.style.overflowWrap = 'anywhere';
                const link = () => {
                    const anchor = document.createElement('a');
                    anchor.target = '_blank';
                    anchor.rel = 'noopener noreferrer';
                    anchor.style.cssText = 'color:inherit;text-decoration:underline;font-size:inherit;';
                    return anchor;
                };
                const sourceLink = link();
                const licenseLink = link();
                content.append(sourceLink, document.createTextNode(' · '), licenseLink);
                credit.append(summary, content);
                desktop.__pacosWallpaper = () => { active = false; clearTimeout(timer); clearTimeout(creditTimer); controller.abort(); credit.remove(); };
                const api = async params => {
                    const response = await fetch('https://commons.wikimedia.org/w/api.php?' + new URLSearchParams({...params, format:'json', formatversion:'2', origin:'*'}), {signal:controller.signal});
                    if (!response.ok) throw new Error('Wallpaper unavailable');
                    return response.json();
                };
                const plain = value => new DOMParser().parseFromString(value || '', 'text/html').body.textContent.trim();
                const refresh = async () => {
                    if (!active || !desktop.isConnected) return;
                    try {
                        const day = new Date().toISOString().slice(0,10);
                        const expanded = await api({action:'expandtemplates', text:'{{Potd/' + day + '}}', prop:'wikitext'});
                        const name = expanded.expandtemplates.wikitext.trim();
                        const data = await api({action:'query', titles:'File:' + name, prop:'imageinfo', iiprop:'url|extmetadata|mime', iiurlwidth:'2560'});
                        const info = data.query.pages[0].imageinfo[0];
                        const meta = info.extmetadata;
                        const license = plain(meta.LicenseShortName?.value);
                        const author = plain(meta.Artist?.value);
                        const restrictions = plain(meta.Restrictions?.value);
                        const url = new URL(info.thumburl || info.url);
                        const source = new URL(info.descriptionurl);
                        if (!/^CC BY(-SA)? [0-9.]+$|^CC0$|^Public domain$/i.test(license) || !author || restrictions || !info.mime.startsWith('image/') || !['https://upload.wikimedia.org', 'https://thumb.wikimedia.org'].includes(url.origin) || source.origin !== 'https://commons.wikimedia.org') throw new Error('Unsupported wallpaper license');
                        if (!active || !desktop.isConnected) return;
                        const licenseUrl = new URL(plain(meta.LicenseUrl?.value) || 'https://commons.wikimedia.org/wiki/Commons:Licensing', source);
                        if (!['https:', 'http:'].includes(licenseUrl.protocol)) throw new Error('Unsupported license URL');
                        sourceLink.textContent = name + ' · ' + author;
                        sourceLink.href = source.href;
                        licenseLink.textContent = license;
                        licenseLink.href = licenseUrl.href;
                        if (currentImage !== url.href || !credit.isConnected) {
                            currentImage = url.href;
                            credit.open = true;
                            clearTimeout(creditTimer);
                            creditTimer = setTimeout(() => {
                                if (!credit.matches(':hover') && !credit.contains(document.activeElement)) credit.open = false;
                            }, 60000);
                        }
                        if (!credit.isConnected) desktop.appendChild(credit);
                        desktop.style.backgroundImage = 'url(' + JSON.stringify(url.href) + ')';
                    } catch (error) {
                        if (active) console.warn('PacOS daily wallpaper unavailable', error);
                        if (active) { desktop.style.backgroundImage = 'url(img/wallpaper/9.jpeg)'; clearTimeout(creditTimer); credit.remove(); }
                    } finally {
                        if (active && desktop.isConnected) timer = setTimeout(refresh, 3600000);
                    }
                };
                refresh();
                """, daily);
        component.getElement().getClassList().add(PacosStyle.BACKGROUND.getStyle());

    }
}
