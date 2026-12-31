import {useEffect,useId,useMemo,useRef,useState,useLayoutEffect} from 'react';
import {createPortal} from 'react-dom';
import Icon from '../home/Icon';
import './search-select.css';

const fold=value=>String(value).normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/đ/g,'d').replace(/Đ/g,'D').toLocaleLowerCase('vi').trim();

export default function SearchSelect({name,label,placeholder,options,value,defaultValue='',onChange,disabled=false,loading=false,allowCustom=false,fallbackLabel,icon}){
  const [local,setLocal]=useState(defaultValue),[open,setOpen]=useState(false),[query,setQuery]=useState(''),[active,setActive]=useState(0);
  const [position,setPosition]=useState(null);
  const current=value===undefined?local:value;
  const root=useRef(null),trigger=useRef(null),popup=useRef(null),input=useRef(null);
  const id=useId(),listId=id+'-list';
  const items=useMemo(()=>{
    const all=[{value:'',label:placeholder},...options.filter(option=>option.value!=='')];
    const filtered=all.filter(option=>fold(option.label).includes(fold(query)));
    if(allowCustom&&query.trim()&&!all.some(option=>fold(option.label)===fold(query)||fold(option.value)===fold(query))){
      filtered.push({value:query.trim(),label:'Sử dụng “'+query.trim()+'”'});
    }
    return filtered;
  },[options,query,placeholder,allowCustom]);
  const selected=options.find(option=>option.value===current)?.label||(current?(fallbackLabel||current):placeholder);
  const close=restore=>{setOpen(false);if(restore)trigger.current?.focus({preventScroll:true})};
  const choose=option=>{
    if(value===undefined)setLocal(option.value);
    onChange?.(option.value);close(true);
  };
  useLayoutEffect(()=>{
    if(!open)return;
    const place=()=>{
      if(!root.current)return;
      const rect=root.current.getBoundingClientRect();
      const width=Math.min(Math.max(rect.width,280),window.innerWidth-24);
      const viewport=window.visualViewport;
      const below=(viewport?viewport.offsetTop+viewport.height:window.innerHeight)-rect.bottom-12;
      const above=rect.top-(viewport?.offsetTop||0)-12;
      const flip=below<200&&above>below;
      setPosition({left:Math.max(12,Math.min(rect.left,window.innerWidth-width-12)),width,
        top:flip?undefined:rect.bottom+6,bottom:flip?window.innerHeight-rect.top+6:undefined,
        maxHeight:Math.max(100,Math.min(350,(flip?above:below)-6))});
    };
    place();window.addEventListener('resize',place);window.addEventListener('scroll',place,true);
    window.visualViewport?.addEventListener('resize',place);
    window.visualViewport?.addEventListener('scroll',place);
    return()=>{
      window.removeEventListener('resize',place);window.removeEventListener('scroll',place,true);
      window.visualViewport?.removeEventListener('resize',place);window.visualViewport?.removeEventListener('scroll',place);
    };
  },[open]);
  useEffect(()=>{
    if(!open)return;
    input.current?.focus();
    const outside=event=>{if(!root.current?.contains(event.target)&&!popup.current?.contains(event.target))close(false)};
    const focus=event=>{if(!root.current?.contains(event.target)&&!popup.current?.contains(event.target))setOpen(false)};
    document.addEventListener('pointerdown',outside);document.addEventListener('focusin',focus);
    return()=>{document.removeEventListener('pointerdown',outside);document.removeEventListener('focusin',focus)};
  },[open]);
  useEffect(()=>{if(disabled)setOpen(false)},[disabled]);
  useEffect(()=>{if(open)document.getElementById(id+'-option-'+active)?.scrollIntoView({block:'nearest'})},[active,open,id,items]);
  const show=()=>{setQuery('');setActive(0);setOpen(true)};
  const keyboard=event=>{
    if(event.nativeEvent.isComposing)return;
    if(event.key==='Escape'){event.preventDefault();event.stopPropagation();close(true)}
    else if(event.key==='Tab'){
      event.preventDefault();
      const controls=[...document.querySelectorAll('a[href],button:not(:disabled),input:not([type=hidden]):not(:disabled),select:not(:disabled),textarea:not(:disabled),[tabindex="0"]')]
        .filter(element=>element.tabIndex>=0&&element.getClientRects().length&&!popup.current?.contains(element));
      const next=controls[controls.indexOf(trigger.current)+(event.shiftKey?-1:1)];
      close(false);(next||trigger.current)?.focus({preventScroll:true});
    }
    else if(event.key==='ArrowDown'||event.key==='ArrowUp'){
      event.preventDefault();
      setActive(index=>items.length?(index+(event.key==='ArrowDown'?1:-1)+items.length)%items.length:0);
    }else if(event.key==='Enter'){
      event.preventDefault();
      if(items[active])choose(items[active]);
    }
  };
  return <div ref={root} className="jc-search-select">
    {icon&&<Icon name={icon} size={20}/>}
    <input type="hidden" name={name} value={current} disabled={disabled}/>
    <button ref={trigger} className="jc-select-trigger" type="button" disabled={disabled} aria-label={label}
      aria-expanded={open} aria-haspopup="dialog" aria-controls={open?id:undefined}
      onClick={()=>open?close(false):show()} onKeyDown={event=>{if(event.key==='ArrowDown'||event.key==='ArrowUp'){event.preventDefault();show()}}}>
      <span>{selected}</span><Icon name="down" size={14}/>
    </button>
    {open&&createPortal(<section ref={popup} id={id} role="dialog" aria-label={'Chọn '+label.toLocaleLowerCase('vi')} className="jc-select-popover" style={position||{}} onKeyDown={keyboard}>
      <div className="jc-select-search"><Icon name="search" size={16}/><input ref={input} type="text" role="combobox"
        aria-label={'Tìm '+label.toLocaleLowerCase('vi')} aria-autocomplete="list" aria-expanded="true"
        aria-controls={listId} aria-activedescendant={items[active]?id+'-option-'+active:undefined}
        value={query} maxLength={200} autoComplete="off" placeholder="Nhập để tìm kiếm…"
        onChange={event=>{setQuery(event.target.value);setActive(0)}}/></div>
      <ul id={listId} role="listbox" aria-label={label}>
        {items.map((option,index)=><li key={option.value} id={id+'-option-'+index} role="option" aria-selected={current===option.value}
          className={index===active?'is-highlighted':''} onMouseEnter={()=>setActive(index)}
          onPointerDown={event=>event.preventDefault()} onClick={()=>choose(option)}>
          <span>{option.label}</span>{current===option.value&&<Icon name="check" size={16}/>}
        </li>)}
      </ul>
      {loading?<p className="jc-select-empty" role="status">Đang tải lựa chọn…</p>:
        !items.length&&<p className="jc-select-empty" role="status">Không có lựa chọn phù hợp.</p>}
    </section>,document.body)}
  </div>;
}
